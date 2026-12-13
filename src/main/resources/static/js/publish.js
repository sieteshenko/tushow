// Solicitud de publicación de artistas.
import { api } from './api.js';
import { createCalendar } from './calendar.js';
import { REGIONES } from './regiones.js';
import { loginRequired } from './auth.js';
import { MAX_GALLERY, MAX_TOTAL, prepareImage, prepareMedia, uploadProgressText } from './media-prep.js';
import { loadSession, session } from './store.js';
import { formatDate, h } from './util.js';

const DEFAULT_HOURS = { horaDesde: '18:00', horaHasta: '23:00' };

let renderGate = () => {};

/** Se llama al entrar a #/publicar y cuando cambia la sesión. */
export function renderPublish() {
  renderGate();
}

function packageRow(name = '', minutes = '') {
  const row = h('fieldset', { class: 'package-row' },
    h('input', { name: 'paquete-nombre', placeholder: 'Ej: Show acústico', 'aria-label': 'Nombre de la opción', value: name, required: true }),
    h('input', { name: 'paquete-minutos', type: 'number', min: '1', placeholder: 'Minutos', 'aria-label': 'Duración en minutos', value: minutes, required: true }),
    h('input', { name: 'paquete-precio', type: 'number', min: '1', placeholder: 'Precio CLP', 'aria-label': 'Precio en pesos', required: true }),
    h('button', { type: 'button', class: 'remove', 'aria-label': 'Quitar opción', onclick: () => row.remove() }, '✕'),
    h('textarea', { name: 'paquete-descripcion', placeholder: 'Describe esta opción de show', 'aria-label': 'Descripción de la opción' }));
  return row;
}

export function initPublish() {
  const form = document.getElementById('publish-form');
  const { elements } = form;
  const packageList = document.getElementById('publish-packages');
  const hoursList = document.getElementById('publish-hours');
  const status = document.getElementById('publish-status');
  const submit = form.querySelector('[type="submit"]');
  const availability = new Map();

  const photoInput = elements.foto;
  const photoPreview = document.getElementById('publish-photo-preview');
  const photoRemove = document.getElementById('publish-photo-remove');
  const photoStatus = document.getElementById('photo-status');
  const galleryInput = elements.galeria;
  const galleryList = document.getElementById('publish-gallery');
  const galleryAdd = document.getElementById('gallery-add');
  const galleryStatus = document.getElementById('gallery-status');
  let photo = null;
  const gallery = [];

  const totalSize = () => (photo?.blob.size || 0) + gallery.reduce((sum, item) => sum + item.blob.size, 0);

  const fillCities = () => {
    const region = REGIONES.find((r) => r.region === elements.region.value);
    elements.comuna.replaceChildren(...region.comunas.map((name) => h('option', { value: name }, name)));
  };
  elements.region.append(...REGIONES.map((r) => h('option', { value: r.region }, r.region)));
  elements.region.addEventListener('change', fillCities);
  fillCities();

  function renderPhoto() {
    photoPreview.replaceChildren(photo
      ? h('img', { src: photo.url, alt: '' })
      : h('span', { class: 'photo-icon' }, elements.icono.value));
    photoRemove.hidden = !photo;
  }

  function setPhoto(item) {
    if (photo) URL.revokeObjectURL(photo.url);
    photo = item;
    renderPhoto();
  }

  elements.icono.addEventListener('change', renderPhoto);
  photoRemove.addEventListener('click', () => {
    setPhoto(null);
    photoStatus.textContent = '';
  });
  photoInput.addEventListener('change', async () => {
    const [file] = photoInput.files;
    photoInput.value = '';
    if (!file) return;
    photoStatus.textContent = 'Preparando foto…';
    try {
      const item = await prepareImage(file, 1200);
      if (totalSize() - (photo?.blob.size || 0) + item.blob.size > MAX_TOTAL) {
        URL.revokeObjectURL(item.url);
        throw new Error('Se supera el máximo de 115 MB entre todos los archivos.');
      }
      setPhoto(item);
      photoStatus.textContent = '';
    } catch (error) {
      photoStatus.textContent = error.message;
    }
  });

  function renderGallery() {
    galleryList.replaceChildren(...gallery.map((item, index) =>
      h('div', { class: 'media-item' },
        item.kind === 'image'
          ? h('img', { src: item.url, alt: '' })
          : h('video', { src: item.url, muted: true, playsinline: true, preload: 'metadata' }),
        item.kind === 'video' && h('span', { class: 'media-kind' }, '▶ Video'),
        h('button', {
          type: 'button',
          class: 'remove',
          'aria-label': `Quitar ${item.kind === 'image' ? 'foto' : 'video'} ${index + 1}`,
          onclick: () => {
            URL.revokeObjectURL(item.url);
            gallery.splice(index, 1);
            galleryStatus.textContent = '';
            renderGallery();
          },
        }, '✕'))));
    galleryAdd.hidden = gallery.length >= MAX_GALLERY;
  }

  galleryInput.addEventListener('change', async () => {
    const files = [...galleryInput.files];
    galleryInput.value = '';
    if (!files.length) return;

    const problems = [];
    galleryStatus.textContent = 'Preparando archivos…';
    for (const file of files) {
      if (gallery.length >= MAX_GALLERY) {
        problems.push(`Puedes subir hasta ${MAX_GALLERY} archivos.`);
        break;
      }
      try {
        const item = await prepareMedia(file);
        if (totalSize() + item.blob.size > MAX_TOTAL) {
          URL.revokeObjectURL(item.url);
          throw new Error(`${file.name}: se supera el máximo de 115 MB entre todos los archivos.`);
        }
        gallery.push(item);
      } catch (error) {
        problems.push(error.message);
      }
    }
    renderGallery();
    galleryStatus.textContent = problems.join(' ');
  });

  function renderHours() {
    hoursList.replaceChildren(...[...availability].sort(([a], [b]) => a.localeCompare(b)).map(([date, hours]) => {
      const input = (key, label) => h('label', { class: 'field' },
        h('span', {}, label),
        h('input', {
          type: 'time',
          required: true,
          value: hours[key],
          onchange: (event) => { hours[key] = event.target.value; },
        }));
      return h('div', { class: 'hours-row' },
        h('strong', {}, formatDate(date)), input('horaDesde', 'Desde'), input('horaHasta', 'Hasta'));
    }));
  }

  const calendar = createCalendar(document.getElementById('publish-calendar'), {
    isSelected: (iso) => availability.has(iso),
    onPick: (iso) => {
      if (availability.has(iso)) availability.delete(iso);
      else availability.set(iso, { ...DEFAULT_HOURS });
      renderHours();
    },
  });

  function reset() {
    form.reset();
    fillCities();
    availability.clear();
    renderHours();
    calendar.render();
    packageList.replaceChildren(packageRow('Show mínimo', '15'));
    setPhoto(null);
    gallery.splice(0).forEach((item) => URL.revokeObjectURL(item.url));
    renderGallery();
    photoStatus.textContent = '';
    galleryStatus.textContent = '';
    fillContact();
  }

  // El contacto parte con los datos de la cuenta; se puede cambiar.
  function fillContact() {
    const user = session.user;
    if (!user) return;
    if (!elements.nombreContacto.value) elements.nombreContacto.value = user.nombre;
    if (!elements.correoContacto.value) elements.correoContacto.value = user.correo;
  }

  // Sin sesión, en lugar del formulario se muestra el aviso para ingresar.
  const gate = h('div');
  form.before(gate);
  renderGate = () => {
    const required = loginRequired('Para publicar tu show necesitas una cuenta. Así podrás editarlo y cargar fechas después.');
    gate.replaceChildren(...(required ? [required] : []));
    form.hidden = Boolean(required);
    fillContact();
  };

  document.getElementById('add-package').addEventListener('click', () => {
    const row = packageRow();
    packageList.append(row);
    row.querySelector('input').focus();
  });

  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    const text = (name) => elements[name].value.trim();
    const paquetes = [...packageList.children].map((row) => {
      const value = (name) => row.querySelector(`[name="paquete-${name}"]`).value.trim();
      return {
        nombre: value('nombre'),
        descripcion: value('descripcion'),
        duracionMinutos: Number(value('minutos')),
        precio: Number(value('precio')),
      };
    });

    let problem = '';
    if (!text('nombreArtistico') || !text('nombreContacto') || !text('correoContacto') || !text('biografia')) {
      problem = 'Completa nombre artístico, nombre de contacto, correo y descripción.';
    } else if (!paquetes.length) {
      problem = 'Agrega al menos una opción de duración y precio.';
    } else if (!availability.size) {
      problem = 'Selecciona al menos un día disponible.';
    } else if ([...availability.values()].some((slot) => slot.horaHasta <= slot.horaDesde)) {
      problem = 'La hora de término debe ser posterior a la de inicio.';
    }
    if (problem) {
      status.textContent = problem;
      return;
    }

    const hasFiles = Boolean(photo || gallery.length);
    submit.disabled = true;
    status.textContent = hasFiles ? 'Subiendo archivos… 0%' : 'Enviando solicitud…';
    try {
      const artist = await api.crearArtista({
        nombreArtistico: text('nombreArtistico'),
        nombreContacto: text('nombreContacto'),
        correoContacto: text('correoContacto'),
        telefonoContacto: text('telefonoContacto') || null,
        biografia: text('biografia'),
        region: text('region'),
        comuna: text('comuna'),
        icono: elements.icono.value,
        categoria: text('categoria'),
        paquetes,
        disponibilidades: [...availability]
          .sort(([a], [b]) => a.localeCompare(b))
          .map(([fecha, hours]) => ({ fecha, ...hours })),
      }, { foto: photo, galeria: gallery }, (progress) => {
        if (hasFiles) status.textContent = uploadProgressText(progress);
      });
      reset();
      // La cuenta ahora tiene un show: aparece "Mi show" en Mi cuenta.
      loadSession();
      status.replaceChildren(
        `¡Solicitud recibida! ${artist.nombreArtistico} quedó pendiente de revisión. Puedes seguirla en `,
        h('a', { class: 'link', href: '#/mi-show' }, 'Mi show'),
        '.');
    } catch (error) {
      status.textContent = `No pudimos registrar el show: ${error.message}`;
    } finally {
      submit.disabled = false;
    }
  });

  reset();
}
