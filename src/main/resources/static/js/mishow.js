// Panel "Mi show": fechas, opciones, perfil, fotos y reservas recibidas de los shows de la cuenta.
import { api } from './api.js';
import { loginRequired } from './auth.js';
import { bookingState } from './bookings.js';
import { createCalendar } from './calendar.js';
import { ACCEPT_MEDIA, ACCEPT_PHOTO, MAX_GALLERY, prepareImage, prepareMedia, uploadProgressText } from './media-prep.js';
import { REGIONES } from './regiones.js';
import { session } from './store.js';
import { formatDate, h, money, safeImageUrl, toISODate } from './util.js';

const TABS = [
  ['fechas', 'Fechas'],
  ['opciones', 'Opciones'],
  ['perfil', 'Perfil'],
  ['fotos', 'Fotos'],
  ['reservas', 'Reservas'],
];
const STATES = {
  PUBLICADO: 'Publicado',
  PENDIENTE_REVISION: 'En revisión',
  RECHAZADO: 'Rechazado',
  BORRADOR: 'Borrador',
  SUSPENDIDO: 'Suspendido',
  INACTIVO: 'Inactivo',
};

const state = { shows: [], selected: null, tab: 'fechas', loadedFor: null, onPublicChange: () => {} };

export function initMiShow(onPublicChange) {
  state.onPublicChange = onPublicChange;
}

const container = () => document.getElementById('mishow-content');
const current = () => state.shows.find((s) => s.id === state.selected);
const field = (label, control) => h('label', { class: 'field' }, h('span', {}, label), control);
const time = (value) => value?.slice(0, 5) || '';

/** Opciones de un <select> del formulario de Publicar (categorías, íconos), para no repetir listas. */
function optionsFrom(name) {
  const select = document.querySelector(`#publish-form [name="${name}"]`);
  return [...select.options].map((option) => [option.value, option.textContent]);
}

function select(name, options, value) {
  const element = h('select', { name },
    options.map(([optionValue, text]) => h('option', { value: optionValue }, text)));
  if (value != null) element.value = value;
  return element;
}

// ---------------------------------------------------------------- carga y estructura

export async function renderMiShow() {
  const root = container();
  const title = h('h2', { class: 'view-title', tabindex: '-1' }, 'Mi show');
  const required = loginRequired('Ingresa para administrar tu show.');
  if (required) {
    state.loadedFor = null;
    return root.replaceChildren(title, required);
  }

  const userId = session.user.id;
  if (state.loadedFor !== userId) {
    root.replaceChildren(title, h('p', { class: 'state' }, 'Cargando tu show…'));
    try {
      state.shows = await api.misShows();
      state.loadedFor = userId;
    } catch (error) {
      return root.replaceChildren(title, h('p', { class: 'state' }, `No pudimos cargar tu show: ${error.message}`));
    }
  }

  if (!state.shows.length) {
    return root.replaceChildren(title,
      h('div', { class: 'panel' },
        h('p', {}, 'Aún no tienes shows en tu cuenta.'),
        h('a', { class: 'primary', href: '#/publicar' }, 'Publicar mi show')));
  }
  if (!current()) state.selected = state.shows[0].id;
  draw();
}

/** Reemplaza el show con la versión que devolvió el servidor y vuelve a dibujar. */
function update(show, message) {
  state.shows = state.shows.map((s) => (s.id === show.id ? show : s));
  draw(message);
  state.onPublicChange();
}

function draw(message = '') {
  const show = current();
  const status = h('p', { class: 'form-status', role: 'status' }, message);

  const picker = state.shows.length > 1 && h('div', { class: 'chips scroller show-picker', role: 'group', 'aria-label': 'Tus shows' },
    state.shows.map((s) => h('button', {
      type: 'button',
      'aria-pressed': String(s.id === show.id),
      onclick: () => {
        state.selected = s.id;
        draw();
      },
    }, s.perfil.nombreArtistico)));

  const tabs = h('div', { class: 'tabs', role: 'tablist' },
    TABS.map(([id, label]) => h('button', {
      type: 'button',
      role: 'tab',
      'aria-selected': String(state.tab === id),
      onclick: () => {
        state.tab = id;
        draw();
      },
    }, label, id === 'reservas' && show.reservas.length ? ` (${show.reservas.length})` : '')));

  const run = async (action, okMessage) => {
    status.textContent = 'Guardando…';
    try {
      update(await action(), okMessage);
    } catch (error) {
      status.textContent = error.message;
    }
  };

  const panels = { fechas: datesTab, opciones: optionsTab, perfil: profileTab, fotos: photosTab, reservas: bookingsTab };

  container().replaceChildren(...[
    h('h2', { class: 'view-title', tabindex: '-1' }, 'Mi show'),
    picker,
    header(show),
    tabs,
    status,
    h('div', { class: 'tab-panel', role: 'tabpanel' }, panels[state.tab](show, run, status)),
  ].filter(Boolean));
}

function header(show) {
  const review = show.cambio?.estado === 'PENDIENTE'
    ? h('p', { class: 'notice' }, 'Tienes cambios de perfil o fotos en revisión. Mientras tanto, el público ve la versión anterior.')
    : show.cambio?.estado === 'RECHAZADO'
      ? h('p', { class: 'notice' }, `Tu último cambio no fue aprobado: ${show.cambio.motivoRechazo || 'sin motivo'}. Puedes corregirlo y enviarlo otra vez.`)
      : null;
  const rejected = show.estado === 'RECHAZADO' && h('p', { class: 'notice' },
    `Tu solicitud fue rechazada: ${show.motivoRechazo || 'sin motivo'}. Corrige tu perfil y se enviará de nuevo a revisión.`);

  return h('div', { class: 'mishow-header' },
    h('div', {},
      h('p', { class: 'account-name' }, show.perfil.nombreArtistico),
      h('p', { class: 'account-badges' },
        h('span', { class: 'status-pill' }, STATES[show.estado] || show.estado),
        show.estado === 'PUBLICADO' && h('a', { class: 'link', href: `#/artista/${encodeURIComponent(show.slug)}` }, 'Ver ficha pública'))),
    rejected,
    review);
}

// ---------------------------------------------------------------- fechas (al instante)

function datesTab(show, run) {
  const taken = new Set(show.fechas.map((f) => f.fecha));
  let picked = '';
  const from = h('input', { type: 'time', value: '18:00', 'aria-label': 'Desde' });
  const to = h('input', { type: 'time', value: '23:00', 'aria-label': 'Hasta' });
  const add = h('button', { type: 'submit', class: 'primary', disabled: true }, 'Agregar fecha');
  const pickedText = h('p', { class: 'hint' }, 'Elige un día en el calendario.');

  const calendarBox = h('div', { class: 'calendar-box' });
  const calendar = createCalendar(calendarBox, {
    isEnabled: (iso) => !taken.has(iso),
    isSelected: (iso) => iso === picked,
    onPick: (iso) => {
      picked = iso;
      add.disabled = false;
      pickedText.textContent = `Día elegido: ${formatDate(iso)}`;
      calendar.render();
    },
  });

  const form = h('form', { class: 'panel' },
    h('h3', { class: 'step' }, 'Agregar una fecha disponible'),
    calendarBox,
    pickedText,
    h('div', { class: 'hours-row' }, field('Desde', from), field('Hasta', to)),
    add);
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    if (!picked) return;
    run(() => api.agregarFecha(show.id, { fecha: picked, horaDesde: from.value, horaHasta: to.value }),
      `Agregaste el ${formatDate(picked)}. Ya se puede reservar.`);
  });

  const list = show.fechas.length
    ? show.fechas.map((f) => h('div', { class: 'booking-row' },
      h('div', {},
        h('h3', {}, formatDate(f.fecha)),
        h('p', {}, `${time(f.horaDesde)} a ${time(f.horaHasta)} hrs`)),
      f.conReservas
        ? h('span', { class: 'status-pill' }, 'Con reservas')
        : h('button', {
          type: 'button',
          class: 'secondary small',
          'aria-label': `Quitar ${formatDate(f.fecha)}`,
          onclick: () => run(() => api.quitarFecha(show.id, f.id), 'Fecha quitada.'),
        }, 'Quitar')))
    : [h('p', { class: 'state' }, 'No tienes fechas próximas. Agrega una para que puedan reservarte.')];

  return [h('p', { class: 'hint' }, 'Las fechas se publican al instante.'), ...list, form];
}

// ---------------------------------------------------------------- opciones (al instante)

function optionForm(values, buttonText, onSave) {
  const input = (name, attrs) => h('input', { name, value: values[name] ?? '', ...attrs });
  const form = h('form', { class: 'package-row' },
    input('nombre', { placeholder: 'Nombre de la opción', 'aria-label': 'Nombre de la opción', required: true }),
    input('duracionMinutos', { type: 'number', min: '1', max: '1439', placeholder: 'Minutos', 'aria-label': 'Duración en minutos', required: true }),
    input('precio', { type: 'number', min: '1', placeholder: 'Precio CLP', 'aria-label': 'Precio en pesos', required: true }),
    h('textarea', { name: 'descripcion', placeholder: 'Descripción', 'aria-label': 'Descripción', value: values.descripcion ?? '' }),
    h('button', { type: 'submit', class: 'secondary small save' }, buttonText));
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(form));
    onSave({
      nombre: data.nombre.trim(),
      descripcion: data.descripcion.trim(),
      duracionMinutos: Number(data.duracionMinutos),
      precio: Number(data.precio),
    });
  });
  return form;
}

function optionsTab(show, run) {
  const rows = show.paquetes.map((p) => h('div', { class: `option${p.activo ? '' : ' inactive'}` },
    h('p', { class: 'option-head' },
      h('strong', {}, p.activo ? `${p.nombre} · ${money(p.precio)}` : `${p.nombre} (desactivada)`),
      p.activo
        ? h('button', { type: 'button', class: 'link', onclick: () => run(() => api.desactivarPaquete(show.id, p.id), 'Opción desactivada.') }, 'Desactivar')
        : h('button', { type: 'button', class: 'link', onclick: () => run(() => api.editarPaquete(show.id, p.id, { ...p, activo: true }), 'Opción activada.') }, 'Activar')),
    optionForm(p, 'Guardar', (datos) => run(() => api.editarPaquete(show.id, p.id, datos), 'Opción guardada.'))));

  return [
    h('p', { class: 'hint' }, 'Los cambios de precio y duración se aplican al instante. Las reservas ya hechas conservan sus condiciones.'),
    ...rows,
    h('h3', { class: 'step' }, 'Nueva opción'),
    optionForm({}, 'Agregar', (datos) => run(() => api.crearPaquete(show.id, datos), 'Opción agregada.')),
  ];
}

// ---------------------------------------------------------------- perfil (a revisión si está publicado)

function profileTab(show, run, status) {
  // Si hay un cambio pendiente, se edita esa versión.
  const base = show.cambio?.estado === 'PENDIENTE' ? show.cambio.propuesto : show.perfil;
  let photo = null;

  const region = select('region', REGIONES.map((r) => [r.region, r.region]), base.region || REGIONES[0].region);
  const comuna = h('select', { name: 'comuna' });
  const fillCities = (value) => {
    const found = REGIONES.find((r) => r.region === region.value) || REGIONES[0];
    comuna.replaceChildren(...found.comunas.map((name) => h('option', { value: name }, name)));
    if (value) comuna.value = value;
  };
  region.addEventListener('change', () => fillCities());
  fillCities(base.comuna);

  const currentPhoto = safeImageUrl(base.urlImagenPerfil);
  const preview = h('div', { class: 'photo-preview', 'aria-hidden': 'true' },
    currentPhoto ? h('img', { src: currentPhoto, alt: '' }) : h('span', { class: 'photo-icon' }, base.icono || '🎤'));
  const photoInput = h('input', { class: 'file-input', type: 'file', accept: ACCEPT_PHOTO, 'aria-label': 'Cambiar foto de perfil' });
  photoInput.addEventListener('change', async () => {
    const [file] = photoInput.files;
    photoInput.value = '';
    if (!file) return;
    try {
      if (photo) URL.revokeObjectURL(photo.url);
      photo = await prepareImage(file, 1200);
      preview.replaceChildren(h('img', { src: photo.url, alt: '' }));
    } catch (error) {
      status.textContent = error.message;
    }
  });

  const text = (name, value, attrs = {}) => h('input', { name, value: value ?? '', ...attrs });
  const form = h('form', {},
    show.estado === 'PUBLICADO' && h('p', { class: 'notice' },
      'Nombre, descripción, ubicación, ícono, categoría y foto se revisan antes de publicarse. Los datos de contacto se guardan al instante y no son públicos.'),
    field('Nombre artístico', text('nombreArtistico', base.nombreArtistico, { required: true, maxlength: '255' })),
    field('Categoría', select('categoria', optionsFrom('categoria'), base.categoria)),
    field('Región', region),
    field('Comuna / ciudad', comuna),
    field('Ícono', select('icono', optionsFrom('icono'), base.icono)),
    h('div', { class: 'field' },
      h('span', {}, 'Foto de perfil'),
      h('div', { class: 'photo-picker' }, preview,
        h('div', { class: 'photo-actions' },
          h('label', { class: 'secondary file-button' }, 'Cambiar foto', photoInput)))),
    field('Sobre tu show', h('textarea', { name: 'biografia', value: base.biografia ?? '' })),
    h('h3', { class: 'step' }, 'Contacto (privado)'),
    field('Nombre de contacto', text('nombreContacto', show.nombreContacto, { autocomplete: 'name' })),
    field('Correo de contacto', text('correoContacto', show.correoContacto, { type: 'email', autocomplete: 'email' })),
    field('Teléfono de contacto', text('telefonoContacto', show.telefonoContacto, { type: 'tel', autocomplete: 'tel' })),
    h('button', { type: 'submit', class: 'primary' }, show.estado === 'PUBLICADO' ? 'Enviar cambios a revisión' : 'Guardar'));

  form.addEventListener('submit', (event) => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(form));
    if (!data.nombreArtistico.trim()) {
      status.textContent = 'Ingresa el nombre artístico.';
      return;
    }
    run(() => api.editarPerfil(show.id, data, photo, (p) => { status.textContent = uploadProgressText(p); }),
      show.estado === 'PUBLICADO'
        ? 'Listo. Contacto guardado; los demás cambios quedaron en revisión.'
        : 'Perfil guardado.');
  });
  return [form];
}

// ---------------------------------------------------------------- fotos (a revisión si está publicado)

function photosTab(show, run, status) {
  const items = show.galeria.map((m, index) => {
    const url = safeImageUrl(m.url);
    return h('div', { class: 'media-item' },
      m.tipo === 'VIDEO'
        ? h('video', { src: url, muted: true, playsinline: true, preload: 'metadata' })
        : h('img', { src: url, alt: '', loading: 'lazy' }),
      m.tipo === 'VIDEO' && h('span', { class: 'media-kind' }, '▶ Video'),
      m.estado === 'PENDIENTE' && h('span', { class: 'media-kind pending' }, 'En revisión'),
      h('button', {
        type: 'button',
        class: 'remove',
        'aria-label': `Quitar ${m.tipo === 'VIDEO' ? 'video' : 'foto'} ${index + 1}`,
        onclick: () => run(() => api.quitarMedio(show.id, m.id), 'Archivo quitado.'),
      }, '✕'));
  });

  const input = h('input', { class: 'file-input', type: 'file', multiple: true, accept: ACCEPT_MEDIA, 'aria-label': 'Agregar fotos o videos' });
  input.addEventListener('change', async () => {
    const files = [...input.files].slice(0, MAX_GALLERY - show.galeria.length);
    input.value = '';
    if (!files.length) return;
    status.textContent = 'Preparando archivos…';
    const prepared = [];
    const problems = [];
    for (const file of files) {
      try {
        prepared.push(await prepareMedia(file));
      } catch (error) {
        problems.push(error.message);
      }
    }
    if (!prepared.length) {
      status.textContent = problems.join(' ');
      return;
    }
    run(() => api.agregarMedios(show.id, prepared, (p) => { status.textContent = uploadProgressText(p); }),
      [show.estado === 'PUBLICADO' ? 'Archivos enviados a revisión.' : 'Archivos agregados.', ...problems].join(' '));
  });

  return [
    h('p', { class: 'hint' }, show.estado === 'PUBLICADO'
      ? 'Las fotos y videos nuevos se publican cuando el admin los aprueba. Quitar uno es inmediato.'
      : `Hasta ${MAX_GALLERY} fotos o videos.`),
    h('div', { class: 'media-grid' }, items),
    show.galeria.length < MAX_GALLERY
      ? h('label', { class: 'secondary file-button' }, '+ Agregar fotos o videos', input)
      : h('p', { class: 'hint' }, `Ya tienes ${MAX_GALLERY} archivos. Quita uno para agregar otro.`),
  ];
}

// ---------------------------------------------------------------- reservas recibidas

function bookingsTab(show) {
  if (!show.reservas.length) return [h('p', { class: 'state' }, 'Aún no recibes reservas.')];
  const today = toISODate();
  const row = (r) => h('article', { class: 'booking-row received' },
    h('div', {},
      h('h3', {}, `${formatDate(r.fechaEvento)} · ${time(r.horaEvento)} hrs · ${r.paquete}`),
      h('p', {}, `${r.nombreCliente} · `,
        h('a', { class: 'link', href: `mailto:${r.correoCliente}` }, r.correoCliente),
        r.telefonoCliente && ' · ',
        r.telefonoCliente && h('a', { class: 'link', href: `tel:${r.telefonoCliente.replace(/[^\d+]/g, '')}` }, r.telefonoCliente)),
      (r.direccionEvento || r.comunaEvento) && h('p', {}, [r.direccionEvento, r.comunaEvento, r.regionEvento].filter(Boolean).join(', ')),
      r.cantidadInvitados > 0 && h('p', {}, `${r.cantidadInvitados} invitados`),
      r.mensajeCliente && h('p', { class: 'booking-message' }, r.mensajeCliente),
      h('p', {}, `Folio ${r.folio} · ${money(r.subtotal)}`)),
    h('span', { class: 'status-pill' }, bookingState(r.estado)));

  const upcoming = show.reservas.filter((r) => r.fechaEvento >= today).reverse();
  const past = show.reservas.filter((r) => r.fechaEvento < today);
  return [
    h('h3', { class: 'step' }, 'Próximas'),
    ...(upcoming.length ? upcoming.map(row) : [h('p', { class: 'hint' }, 'No tienes reservas próximas.')]),
    past.length > 0 && h('h3', { class: 'step' }, 'Anteriores'),
    ...past.map(row),
  ];
}
