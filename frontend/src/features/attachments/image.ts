/**
 * Phone cameras take 4-12 MB pictures. Before uploading, a photo is redrawn at most 1600 px on its long side as a
 * JPEG: usually 200-500 KB, quick on a mobile network, still sharp enough to read a model plate.
 * If the browser can't read the picture (for example an iPhone HEIC photo in a desktop browser), the original goes
 * up unchanged and the server says whether it accepts it.
 */
export const MAX_SIDE = 1600

export function scaledSize(width: number, height: number, max = MAX_SIDE): { width: number; height: number } {
  const long = Math.max(width, height)
  if (long <= max) return { width, height }
  const f = max / long
  return { width: Math.round(width * f), height: Math.round(height * f) }
}

export async function shrinkPhoto(file: File): Promise<{ blob: Blob; name: string }> {
  if (!file.type.startsWith('image/') || typeof createImageBitmap !== 'function') return { blob: file, name: file.name }
  try {
    const bitmap = await createImageBitmap(file) // turns the picture upright using its EXIF orientation
    const { width, height } = scaledSize(bitmap.width, bitmap.height)
    if (width === bitmap.width && file.size < 1_500_000 && file.type === 'image/jpeg') {
      bitmap.close()
      return { blob: file, name: file.name }
    }
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = height
    canvas.getContext('2d')?.drawImage(bitmap, 0, 0, width, height)
    bitmap.close()
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.85))
    if (!blob) return { blob: file, name: file.name }
    return { blob, name: file.name.replace(/\.[^.]+$/, '') + '.jpg' }
  } catch {
    return { blob: file, name: file.name }
  }
}

export function formatSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}
