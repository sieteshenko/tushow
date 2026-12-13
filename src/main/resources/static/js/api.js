// Único punto de contacto con la API de Spring Boot (mismo origen, con la cookie de sesión).

const OFFLINE = 'No hay conexión con el servidor. Inténtalo de nuevo.';

// Token CSRF: el servidor lo deja en la cookie XSRF-TOKEN y debe volver en un encabezado.
function csrfToken() {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : '';
}

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

function parse(status, text) {
  let body = null;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    // La respuesta no es JSON (por ejemplo, un error del proxy).
  }

  if (status < 200 || status >= 300) {
    if (status === 413 && !body?.message) throw new ApiError('Los archivos son demasiado grandes.', status);
    throw new ApiError(body?.message || body?.error || `Error del servidor (${status}).`, status);
  }
  return body;
}

async function request(path, { method = 'GET', json, form } = {}) {
  const headers = {};
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = csrfToken();
  if (json !== undefined) headers['Content-Type'] = 'application/json';

  let response;
  try {
    response = await fetch(path, {
      method,
      headers,
      body: json !== undefined ? JSON.stringify(json) : form,
      credentials: 'same-origin',
    });
  } catch {
    throw new ApiError(OFFLINE, 0);
  }
  return parse(response.status, await response.text());
}

// fetch no informa el avance de una subida; XMLHttpRequest sí.
function upload(method, path, formData, onProgress) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open(method, path);
    xhr.setRequestHeader('X-XSRF-TOKEN', csrfToken());
    xhr.upload.addEventListener('progress', (event) => {
      if (event.lengthComputable) onProgress?.(event.loaded / event.total);
    });
    xhr.addEventListener('load', () => {
      try {
        resolve(parse(xhr.status, xhr.responseText));
      } catch (error) {
        reject(error);
      }
    });
    xhr.addEventListener('error', () => reject(new ApiError(OFFLINE, 0)));
    xhr.send(formData);
  });
}

// "datos" viaja como JSON dentro del formulario, junto a los archivos.
function multipart(datos, files = {}) {
  const form = new FormData();
  if (datos !== undefined) form.append('datos', new Blob([JSON.stringify(datos)], { type: 'application/json' }));
  if (files.foto) form.append('foto', files.foto.blob, files.foto.name);
  for (const item of files.galeria || []) form.append('galeria', item.blob, item.name);
  return form;
}

export const api = {
  // Catálogo público
  artistas: () => request('/api/artistas'),

  // Cuenta
  authConfig: () => request('/api/auth/config'),
  yo: () => request('/api/auth/yo'),
  registro: (datos) => request('/api/auth/registro', { method: 'POST', json: datos }),
  reenviar: (correo) => request('/api/auth/reenviar', { method: 'POST', json: { correo } }),
  verificar: (token) => request('/api/auth/verificar', { method: 'POST', json: { token } }),
  login: (correo, password) => request('/api/auth/login', { method: 'POST', json: { correo, password } }),
  recuperar: (correo) => request('/api/auth/recuperar', { method: 'POST', json: { correo } }),
  restablecer: (token, password) => request('/api/auth/restablecer', { method: 'POST', json: { token, password } }),
  salir: () => request('/api/auth/salir', { method: 'POST' }),

  // Publicar y reservar (con sesión)
  crearArtista: (datos, files, onProgress) => upload('POST', '/api/artistas', multipart(datos, files), onProgress),
  crearReserva: (datos) => request('/api/reservas', { method: 'POST', json: datos }),
  misReservas: () => request('/api/reservas'),

  // Mi show
  misShows: () => request('/api/mi-show'),
  editarPerfil: (id, datos, foto, onProgress) =>
    upload('PUT', `/api/mi-show/${id}/perfil`, multipart(datos, { foto }), onProgress),
  agregarMedios: (id, galeria, onProgress) =>
    upload('POST', `/api/mi-show/${id}/galeria`, multipart(undefined, { galeria }), onProgress),
  quitarMedio: (id, mediaId) => request(`/api/mi-show/${id}/galeria/${mediaId}`, { method: 'DELETE' }),
  crearPaquete: (id, datos) => request(`/api/mi-show/${id}/paquetes`, { method: 'POST', json: datos }),
  editarPaquete: (id, paqueteId, datos) =>
    request(`/api/mi-show/${id}/paquetes/${paqueteId}`, { method: 'PUT', json: datos }),
  desactivarPaquete: (id, paqueteId) => request(`/api/mi-show/${id}/paquetes/${paqueteId}`, { method: 'DELETE' }),
  agregarFecha: (id, datos) => request(`/api/mi-show/${id}/fechas`, { method: 'POST', json: datos }),
  quitarFecha: (id, fechaId) => request(`/api/mi-show/${id}/fechas/${fechaId}`, { method: 'DELETE' }),
};
