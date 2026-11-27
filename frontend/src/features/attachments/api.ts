import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

/** Photos, files and the customer's signature on a job (D-078). The server decides who sees and may change what. */
export const attachmentSchema = z.object({
  id: z.string(),
  kind: z.enum(['PHOTO', 'FILE', 'SIGNATURE']),
  fileName: z.string(),
  contentType: z.string(),
  sizeBytes: z.number(),
  signedByName: z.string().nullish(),
  uploadedBy: z.string().nullish(),
  uploadedByName: z.string().nullish(),
  createdAt: z.string(),
  canDelete: z.boolean(),
})
export type Attachment = z.infer<typeof attachmentSchema>
export type AttachmentKind = Attachment['kind']

const base = (workOrderId: string) => `/v1/work-orders/${workOrderId}/attachments`

export function useAttachments(workOrderId: string, enabled = true) {
  return useQuery({
    queryKey: ['attachments', workOrderId, 'list'],
    queryFn: async () => z.array(attachmentSchema).parse((await httpClient.get(base(workOrderId))).data),
    enabled,
  })
}

/** The file itself. A plain <img src> can't send the access token, so it comes through the API client. */
export function useAttachmentBlob(workOrderId: string, a: Attachment) {
  return useQuery({
    queryKey: ['attachments', workOrderId, 'blob', a.id],
    queryFn: () => fetchAttachment(workOrderId, a.id),
    staleTime: Infinity, // a stored file never changes; a new signature gets a new id
  })
}

export async function fetchAttachment(workOrderId: string, attachmentId: string): Promise<Blob> {
  return (await httpClient.get(`${base(workOrderId)}/${attachmentId}/content`, { responseType: 'blob', timeout: 60_000 })).data as Blob
}

export function useUploadAttachment(workOrderId: string) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success: (i: { kind: AttachmentKind }) => ({ PHOTO: 'Photo added', FILE: 'File added', SIGNATURE: 'Signature saved' })[i.kind] },
    mutationFn: async ({ kind, file, fileName, signedByName }: { kind: AttachmentKind; file: Blob; fileName: string; signedByName?: string }) => {
      const form = new FormData()
      form.append('kind', kind)
      form.append('file', file, fileName)
      if (signedByName) form.append('signedByName', signedByName)
      // "multipart/form-data" stops axios from turning the form into JSON; the browser then adds the boundary itself
      const { data } = await httpClient.post(base(workOrderId), form, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 120_000 })
      return attachmentSchema.parse(data)
    },
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['attachments', workOrderId, 'list'] }),
  })
}

export function useDeleteAttachment(workOrderId: string) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success: 'Removed' },
    mutationFn: async (attachmentId: string) => {
      await httpClient.delete(`${base(workOrderId)}/${attachmentId}`)
    },
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['attachments', workOrderId, 'list'] }),
  })
}
