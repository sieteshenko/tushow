// Cuenta: ingresar, crear cuenta, confirmar correo, recuperar contraseña y "Mi cuenta".
import { api } from './api.js';
import { session, setUser } from './store.js';
import { h } from './util.js';

const RETURN_KEY = 'showbook.volver';
const ROLE_NAMES = { BASICO: 'Básico', ARTISTA: 'Artista', MANAGER: 'Manager', ADMIN: 'Administrador' };
const attemptedTokens = new Set();

export const roleName = (role) => ROLE_NAMES[role] || role;

// ---------------------------------------------------------------- volver a donde estaba

/** Recuerda la página actual para volver a ella después de ingresar. */
export function rememberReturn(hash = location.hash) {
  try {
    if (hash && !/^#\/(ingresar|registro|recuperar|restablecer|verificar)/.test(hash)) {
      sessionStorage.setItem(RETURN_KEY, hash);
    }
  } catch {
    // Sin sessionStorage (modo privado estricto): se vuelve a "Mi cuenta".
  }
}

function goBackAfterLogin() {
  let target = '#/cuenta';
  try {
    target = sessionStorage.getItem(RETURN_KEY) || target;
    sessionStorage.removeItem(RETURN_KEY);
  } catch {
    // Igual que arriba.
  }
  location.hash = target;
}

// ---------------------------------------------------------------- piezas comunes

function field(label, control) {
  return h('label', { class: 'field' }, h('span', {}, label), control);
}

function googleButton() {
  if (!session.google) return null;
  return h('div', { class: 'auth-google' },
    h('a', { class: 'google-button', href: '/oauth2/authorization/google', onclick: () => rememberReturn(readReturn()) },
      h('span', { class: 'google-mark', 'aria-hidden': 'true' }, 'G'),
      'Continuar con Google'),
    h('p', { class: 'auth-or' }, 'o con tu correo'));
}

function readReturn() {
  try {
    return sessionStorage.getItem(RETURN_KEY) || '';
  } catch {
    return '';
  }
}

/** Formulario con botón y mensaje de estado; onSubmit recibe los datos y el elemento de estado. */
function authForm(fields, buttonText, onSubmit) {
  const status = h('p', { class: 'form-status', role: 'status' });
  const submit = h('button', { class: 'primary', type: 'submit' }, buttonText);
  const form = h('form', { novalidate: true }, ...fields, submit, status);
  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(form));
    submit.disabled = true;
    try {
      await onSubmit(data, status, form);
    } catch (error) {
      status.textContent = error.message;
    } finally {
      submit.disabled = false;
    }
  });
  return form;
}

const title = (text) => h('h2', { class: 'view-title', tabindex: '-1' }, text);

// replaceChildren convierte null o false en texto: se filtran las piezas opcionales.
const fill = (container, ...items) => container.replaceChildren(...items.filter(Boolean));

/**
 * Para vistas que exigen sesión. Devuelve null si hay cuenta; si no, el aviso para ingresar
 * (y recuerda la página para volver a ella).
 */
export function loginRequired(message) {
  if (!session.ready) return h('p', { class: 'state' }, 'Cargando…');
  if (session.user) return null;
  return h('div', { class: 'panel login-required' },
    h('p', {}, message),
    h('div', { class: 'auth-actions' },
      h('a', { class: 'primary', href: '#/ingresar', onclick: () => rememberReturn() }, 'Ingresar'),
      h('a', { class: 'secondary', href: '#/registro', onclick: () => rememberReturn() }, 'Crear cuenta')));
}

// ---------------------------------------------------------------- vistas

export function renderLogin(container, query) {
  if (session.user) return goBackAfterLogin();

  const errors = {
    google: 'No pudimos ingresar con Google. Inténtalo de nuevo.',
    'google-correo': 'Tu cuenta de Google no tiene el correo verificado.',
  };
  const resend = h('div');

  const form = authForm([
    field('Correo', h('input', { name: 'correo', type: 'email', required: true, autocomplete: 'email' })),
    field('Contraseña', h('input', { name: 'password', type: 'password', required: true, autocomplete: 'current-password' })),
  ], 'Ingresar', async ({ correo, password }, status) => {
    resend.replaceChildren();
    if (!correo || !password) {
      status.textContent = 'Escribe tu correo y tu contraseña.';
      return;
    }
    status.textContent = 'Ingresando…';
    try {
      // Al cambiar la sesión esta vista se vuelve a dibujar y redirige a donde estaba la persona.
      setUser(await api.login(correo, password));
    } catch (error) {
      status.textContent = error.message;
      if (error.status === 403) {
        resend.replaceChildren(h('button', {
          type: 'button',
          class: 'link',
          onclick: async () => {
            const result = await api.reenviar(correo).catch((e) => ({ message: e.message }));
            status.textContent = result.message;
          },
        }, 'Enviarme un nuevo enlace de confirmación'));
      }
    }
  });

  fill(container, 
    title('Ingresar'),
    errors[query.error] && h('p', { class: 'notice' }, errors[query.error]),
    googleButton(),
    form,
    resend,
    h('p', { class: 'auth-links' },
      h('a', { class: 'link', href: '#/recuperar' }, '¿Olvidaste tu contraseña?'),
      h('span', {}, ' · '),
      h('a', { class: 'link', href: '#/registro' }, 'Crear cuenta')));
}

export function renderRegister(container) {
  if (session.user) return goBackAfterLogin();

  const done = h('div');
  const form = authForm([
    field('Nombre', h('input', { name: 'nombre', required: true, autocomplete: 'name', maxlength: '120' })),
    field('Correo', h('input', { name: 'correo', type: 'email', required: true, autocomplete: 'email' })),
    field('Contraseña (mínimo 8 caracteres)', h('input', { name: 'password', type: 'password', required: true, minlength: '8', autocomplete: 'new-password' })),
    field('Repite la contraseña', h('input', { name: 'repetir', type: 'password', required: true, autocomplete: 'new-password' })),
  ], 'Crear cuenta', async ({ nombre, correo, password, repetir }, status, formElement) => {
    if (!nombre.trim() || !correo.trim()) {
      status.textContent = 'Completa tu nombre y tu correo.';
      return;
    }
    if (password.length < 8) {
      status.textContent = 'La contraseña debe tener al menos 8 caracteres.';
      return;
    }
    if (password !== repetir) {
      status.textContent = 'Las contraseñas no coinciden.';
      return;
    }
    status.textContent = 'Creando cuenta…';
    await api.registro({ nombre, correo, password });
    formElement.hidden = true;
    done.replaceChildren(h('div', { class: 'panel', role: 'status' },
      h('h3', { class: 'step' }, 'Revisa tu correo'),
      h('p', {}, `Te enviamos un enlace a ${correo.trim()} para confirmar tu cuenta. Vence en 24 horas.`),
      h('p', { class: 'hint' }, 'Si no llega en unos minutos, revisa la carpeta de spam.')));
  });

  fill(container, 
    title('Crear cuenta'),
    h('p', { class: 'hint' }, 'Necesitas una cuenta para reservar o publicar tu show.'),
    googleButton(),
    form,
    done,
    h('p', { class: 'auth-links' }, '¿Ya tienes cuenta? ', h('a', { class: 'link', href: '#/ingresar' }, 'Ingresar')));
}

export function renderRecover(container) {
  const form = authForm([
    field('Correo de tu cuenta', h('input', { name: 'correo', type: 'email', required: true, autocomplete: 'email' })),
  ], 'Enviar enlace', async ({ correo }, status) => {
    if (!correo.trim()) {
      status.textContent = 'Escribe tu correo.';
      return;
    }
    status.textContent = 'Enviando…';
    status.textContent = (await api.recuperar(correo)).message;
  });

  fill(container, 
    title('Recuperar contraseña'),
    h('p', { class: 'hint' }, 'Te enviaremos un enlace para crear una nueva contraseña. Vence en 1 hora.'),
    form,
    h('p', { class: 'auth-links' }, h('a', { class: 'link', href: '#/ingresar' }, 'Volver a ingresar')));
}

export function renderReset(container, token) {
  const form = authForm([
    field('Nueva contraseña (mínimo 8 caracteres)', h('input', { name: 'password', type: 'password', required: true, minlength: '8', autocomplete: 'new-password' })),
    field('Repite la contraseña', h('input', { name: 'repetir', type: 'password', required: true, autocomplete: 'new-password' })),
  ], 'Guardar contraseña', async ({ password, repetir }, status) => {
    if (password.length < 8) {
      status.textContent = 'La contraseña debe tener al menos 8 caracteres.';
      return;
    }
    if (password !== repetir) {
      status.textContent = 'Las contraseñas no coinciden.';
      return;
    }
    status.textContent = 'Guardando…';
    setUser(await api.restablecer(token, password));
    location.hash = '#/cuenta';
  });

  fill(container, 
    title('Nueva contraseña'),
    h('p', { class: 'hint' }, 'Por seguridad, se cerrará la sesión en tus otros dispositivos.'),
    form);
}

export async function renderVerify(container, token) {
  const status = h('p', { class: 'state', role: 'status' }, 'Confirmando tu correo…');
  fill(container, title('Confirmar correo'), status);
  // El enlace es de un solo uso: no reintentarlo si la vista se vuelve a dibujar.
  if (attemptedTokens.has(token)) return;
  attemptedTokens.add(token);
  try {
    setUser(await api.verificar(token));
    goBackAfterLogin();
  } catch (error) {
    status.replaceChildren(
      h('span', {}, `${error.message} `),
      h('a', { class: 'link', href: '#/ingresar' }, 'Ir a ingresar'),
      h('span', {}, ' (ahí puedes pedir un enlace nuevo).'));
  }
}

export function renderAccount(container) {
  const required = loginRequired('Ingresa para ver tu cuenta.');
  if (required) return fill(container, title('Mi cuenta'), required);

  // Vuelta desde Google: ir a la página donde estaba antes de ingresar.
  if (/[?&]ingreso=google/.test(location.hash) && readReturn()) return goBackAfterLogin();

  const user = session.user;
  const isArtist = user.tieneShows || user.rol === 'ARTISTA';
  const logout = h('button', {
    type: 'button',
    class: 'secondary',
    onclick: async () => {
      logout.disabled = true;
      await api.salir().catch(() => {});
      setUser(null);
      location.hash = '#/';
    },
  }, 'Cerrar sesión');

  fill(container, 
    title('Mi cuenta'),
    h('div', { class: 'panel account-card' },
      h('p', { class: 'account-name' }, user.nombre),
      h('p', { class: 'hint' }, user.correo),
      h('p', { class: 'account-badges' },
        h('span', { class: 'status-pill' }, roleName(user.rol)),
        user.conGoogle && h('span', { class: 'status-pill muted-pill' }, 'Google'))),
    h('nav', { class: 'account-menu', 'aria-label': 'Mi cuenta' },
      isArtist && h('a', { class: 'menu-item', href: '#/mi-show' }, h('strong', {}, 'Mi show'), h('span', {}, 'Edita tu perfil, opciones, fechas y fotos, y mira tus reservas recibidas')),
      h('a', { class: 'menu-item', href: '#/publicar' }, h('strong', {}, isArtist ? 'Publicar otro show' : 'Publicar mi show'), h('span', {}, 'Envía un show a revisión')),
      h('a', { class: 'menu-item', href: '#/reservas' }, h('strong', {}, 'Mis reservas'), h('span', {}, 'Las reservas que hiciste')),
      user.rol === 'ADMIN' && h('a', { class: 'menu-item', href: '/admin.html' }, h('strong', {}, 'Administración'), h('span', {}, 'Solicitudes, cambios pendientes y usuarios'))),
    logout);
}
