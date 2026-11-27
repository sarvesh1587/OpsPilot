import { fireEvent, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { JobAttachments } from '@/features/attachments/JobAttachments'
import { scaledSize } from '@/features/attachments/image'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

const item = (over: object) => ({
  id: 'a1', kind: 'PHOTO', fileName: 'before.jpg', contentType: 'image/jpeg', sizeBytes: 2048, signedByName: null,
  uploadedBy: 'me', uploadedByName: 'Tara', createdAt: '2026-11-27T05:00:00Z', canDelete: true, ...over,
})

describe('JobAttachments', () => {
  it('lists photos, office files and the signature with who signed', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/work-orders/w1/attachments')
        return { data: [item({}), item({ id: 'a2', kind: 'FILE', fileName: 'quote.pdf', contentType: 'application/pdf' }), item({ id: 'a3', kind: 'SIGNATURE', fileName: 'signature.png', signedByName: 'Mr Mehta', canDelete: false })] }
      return { data: new Blob(['x']) }
    })
    renderAs('MANAGER', <JobAttachments workOrderId="w1" canAddPhotos canAddFiles canSign />)
    expect(await screen.findByRole('button', { name: 'Open photo before.jpg' })).toBeInTheDocument()
    expect(screen.getByText('quote.pdf')).toBeInTheDocument()
    expect(screen.getByText('Signed by Mr Mehta')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Sign again/ })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Attach file/ })).toBeInTheDocument()
  })

  it('the customer only looks: no add, sign or remove buttons', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) =>
      url.endsWith('/attachments') ? { data: [item({ canDelete: false, uploadedByName: null })] } : { data: new Blob(['x']) },
    )
    const user = userEvent.setup()
    renderAs('CUSTOMER', <JobAttachments workOrderId="w1" canAddPhotos={false} canAddFiles={false} canSign={false} customerView />)
    expect(await screen.findByRole('heading', { name: 'Photos and signature' })).toBeInTheDocument()
    await user.click(await screen.findByRole('button', { name: 'Open photo before.jpg' }))
    expect(screen.getByRole('button', { name: /Download/ })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Add photo|Attach file|Take signature/ })).not.toBeInTheDocument()
  })

  it('a chosen document is sent as multipart form data with its kind', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: item({ id: 'n1', kind: 'FILE', fileName: 'quote.pdf', contentType: 'application/pdf' }) })
    renderAs('MANAGER', <JobAttachments workOrderId="w1" canAddPhotos canAddFiles canSign={false} />)
    await screen.findByText(/No photos yet/)
    const pdf = new File(['%PDF-1.7'], 'quote.pdf', { type: 'application/pdf' })
    fireEvent.change(screen.getByTestId('file-input'), { target: { files: [pdf] } })
    await waitFor(() => expect(post).toHaveBeenCalledTimes(1))
    const [url, body, config] = post.mock.calls[0]
    expect(url).toBe('/v1/work-orders/w1/attachments')
    expect((body as FormData).get('kind')).toBe('FILE')
    expect(((body as FormData).get('file') as File).name).toBe('quote.pdf')
    expect(config?.headers).toEqual({ 'Content-Type': 'multipart/form-data' })
  })

  it('a file over 10 MB is stopped before upload', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] })
    const post = vi.spyOn(httpClient, 'post')
    renderAs('MANAGER', <JobAttachments workOrderId="w1" canAddPhotos canAddFiles canSign={false} />)
    await screen.findByRole('button', { name: /Attach file/ })
    const big = new File([new Uint8Array(10 * 1024 * 1024 + 1)], 'big.pdf', { type: 'application/pdf' })
    fireEvent.change(screen.getByTestId('file-input'), { target: { files: [big] } })
    await waitFor(() => expect(screen.queryByRole('status')).not.toBeInTheDocument())
    expect(post).not.toHaveBeenCalled()
  })

  it('photos are scaled down to 1600 px on the long side, small ones stay as they are', () => {
    expect(scaledSize(4000, 3000)).toEqual({ width: 1600, height: 1200 })
    expect(scaledSize(3000, 4000)).toEqual({ width: 1200, height: 1600 })
    expect(scaledSize(800, 600)).toEqual({ width: 800, height: 600 })
  })
})
