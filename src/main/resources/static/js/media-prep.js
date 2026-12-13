// Preparación de fotos y videos antes de subirlos (Publicar y Mi show).

// Deben coincidir con MediaStorage y application.properties.
export const IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const VIDEO_TYPES = { 'video/mp4': 'mp4', 'video/quicktime': 'mov', 'video/webm': 'webm' };
export const MAX_GALLERY = 6;
export const MAX_VIDEO = 50 * 1024 * 1024;
export const MAX_TOTAL = 115 * 1024 * 1024;
export const ACCEPT_PHOTO = IMAGE_TYPES.join(',');
export const ACCEPT_MEDIA = [...IMAGE_TYPES, ...Object.keys(VIDEO_TYPES)].join(',');

// Achica la foto y la vuelve a codificar: pesa menos y pierde los metadatos, como la ubicación GPS.
export async function prepareImage(file, maxSide) {
  if (!IMAGE_TYPES.includes(file.type)) throw new Error(`${file.name}: usa una imagen JPG, PNG o WebP.`);
  let bitmap;
  try {
    bitmap = await createImageBitmap(file);
  } catch {
    throw new Error(`${file.name}: no pudimos leer la imagen.`);
  }
  const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(bitmap.width * scale));
  canvas.height = Math.max(1, Math.round(bitmap.height * scale));
  const context = canvas.getContext('2d');
  context.fillStyle = '#1e1e1e';
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();

  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.85));
  if (!blob) throw new Error(`${file.name}: no pudimos procesar la imagen.`);
  return { blob, name: 'foto.jpg', kind: 'image', url: URL.createObjectURL(blob) };
}

export function prepareVideo(file) {
  const extension = VIDEO_TYPES[file.type];
  if (!extension) throw new Error(`${file.name}: usa un video MP4, MOV o WebM.`);
  if (file.size > MAX_VIDEO) throw new Error(`${file.name}: el video supera los 50 MB.`);
  return { blob: file, name: `video.${extension}`, kind: 'video', url: URL.createObjectURL(file) };
}

/** Foto o video para la galería, con el mensaje correcto si el formato no sirve. */
export function prepareMedia(file) {
  if (!IMAGE_TYPES.includes(file.type) && !VIDEO_TYPES[file.type]) {
    throw new Error(`${file.name}: usa una foto JPG, PNG o WebP, o un video MP4, MOV o WebM.`);
  }
  return file.type.startsWith('video/') ? prepareVideo(file) : prepareImage(file, 1920);
}

export function uploadProgressText(progress) {
  return progress < 1 ? `Subiendo archivos… ${Math.floor(progress * 100)}%` : 'Guardando…';
}
