// Admin: cambios pendientes de shows publicados y perfiles de usuario.
// Todo el texto se inserta como texto (nunca como HTML): lo escriben los artistas y usuarios.
(() => {
  const ROLES = [['BASICO', 'Básico'], ['ARTISTA', 'Artista'], ['MANAGER', 'Manager'], ['ADMIN', 'Administrador']];
  const MEDIA = /^\/media\/[0-9a-f]{32}\.(jpg|png|webp|mp4|mov|webm)$/;

  function el(tag, props = {}, ...children) {
    const element = document.createElement(tag);
    for (const [key, value] of Object.entries(props)) {
      if (value === null || value === undefined || value === false) continue;
      if (key.startsWith('on')) element.addEventListener(key.slice(2), value);
      else if (key === 'value') element.value = value;
      else element.setAttribute(key, value === true ? '' : value);
    }
    element.append(...children.flat().filter((c) => c !== null && c !== undefined && c !== false));
    return element;
  }

  async function api(path, options = {}) {
    const response = await fetch(path, {
      ...options,
      headers: options.body ? { 'Content-Type': 'application/json' } : {},
    });
    const text = await response.text();
    let body = null;
    try {
      body = text ? JSON.parse(text) : null;
    } catch {
      // Sin JSON.
    }
    if (!response.ok) throw new Error(body?.message || `HTTP ${response.status}`);
    return body;
  }

  // ------------------------------------------------------------ cambios pendientes

  const FIELDS = [
    ['nombreArtistico', 'Nombre'],
    ['categoria', 'Categoría'],
    ['region', 'Región'],
    ['comuna', 'Comuna'],
    ['icono', 'Ícono'],
    ['biografia', 'Descripción'],
    ['urlImagenPerfil', 'Foto de perfil'],
  ];

  function value(key, perfil) {
    const v = perfil?.[key];
    if (key === 'urlImagenPerfil') {
      return MEDIA.test(v || '') ? el('img', { src: v, alt: 'Foto de perfil' }) : 'Sin foto';
    }
    return v || '—';
  }

  function changeCard(cambio, reload) {
    const status = el('p', { class: 'user-status', role: 'status' });
    const rows = FIELDS.map(([key, label]) => {
      const changed = (cambio.actual?.[key] || '') !== (cambio.propuesto?.[key] || '');
      return el('tr', {},
        el('th', {}, label),
        el('td', {}, value(key, cambio.actual)),
        el('td', { class: changed ? 'changed' : null }, value(key, cambio.propuesto)));
    });

    const medias = (cambio.mediasPendientes || []).filter((m) => MEDIA.test(m.url)).map((m) =>
      m.tipo === 'VIDEO'
        ? el('video', { class: 'media', src: m.url, controls: true, preload: 'metadata' })
        : el('a', { href: m.url, target: '_blank', rel: 'noopener' }, el('img', { class: 'media', src: m.url, alt: 'Foto nueva' })));

    const act = async (path, body, done) => {
      buttons.forEach((b) => { b.disabled = true; });
      try {
        await api(path, { method: 'PATCH', body: body ? JSON.stringify(body) : undefined });
        status.textContent = done;
        setTimeout(reload, 600);
      } catch (error) {
        status.textContent = error.message;
        status.classList.add('error');
        buttons.forEach((b) => { b.disabled = false; });
      }
    };

    const buttons = [
      el('button', {
        class: 'btn-reject',
        type: 'button',
        onclick: () => {
          const motivo = prompt('Motivo del rechazo (lo verá el artista):');
          if (motivo && motivo.trim()) act(`/api/admin/cambios/${cambio.id}/rechazar`, { motivo: motivo.trim() }, 'Cambio rechazado.');
        },
      }, '❌ Rechazar'),
      el('button', {
        class: 'btn-approve',
        type: 'button',
        onclick: () => act(`/api/admin/cambios/${cambio.id}/aprobar`, null, 'Cambio aprobado y publicado.'),
      }, '✅ Aprobar'),
    ];

    return el('div', { class: 'artist-card' },
      el('div', { class: 'artist-header' },
        el('div', {},
          el('h3', {}, cambio.actual?.nombreArtistico || cambio.slug),
          el('small', {}, `${cambio.slug} · ${cambio.correoDuenio || 'sin cuenta'}`)),
        el('a', { href: `/#/artista/${encodeURIComponent(cambio.slug)}`, target: '_blank', rel: 'noopener' }, 'Ver ficha pública')),
      el('table', { class: 'compare' },
        el('thead', {}, el('tr', {}, el('th', {}), el('th', {}, 'Actual'), el('th', {}, 'Propuesto'))),
        el('tbody', {}, rows)),
      medias.length > 0 && el('div', { class: 'section' }, el('h4', {}, 'Fotos y videos nuevos'), el('div', { class: 'gallery' }, medias)),
      el('div', { class: 'actions' }, buttons),
      status);
  }

  async function loadChanges() {
    const list = document.getElementById('cambios-lista');
    list.replaceChildren(el('p', {}, 'Cargando cambios…'));
    try {
      const cambios = await api('/api/admin/cambios');
      list.replaceChildren(...(cambios.length
        ? cambios.map((c) => changeCard(c, loadChanges))
        : [el('p', {}, '🎉 No hay cambios pendientes.')]));
    } catch (error) {
      list.replaceChildren(el('p', { class: 'user-status error' }, `No se pudieron cargar los cambios: ${error.message}`));
    }
  }

  // ------------------------------------------------------------ usuarios

  function userRow(usuario) {
    const status = el('span', { class: 'user-status', role: 'status' });
    const select = el('select', { 'aria-label': `Perfil de ${usuario.correo}` },
      ROLES.map(([value, label]) => el('option', { value }, label)));
    select.value = usuario.rol;
    let saved = usuario.rol;

    select.addEventListener('change', async () => {
      select.disabled = true;
      status.classList.remove('error');
      status.textContent = 'Guardando…';
      try {
        const actualizado = await api(`/api/admin/usuarios/${usuario.id}/rol`, {
          method: 'PATCH',
          body: JSON.stringify({ rol: select.value }),
        });
        saved = actualizado.rol;
        status.textContent = 'Guardado';
      } catch (error) {
        select.value = saved;
        status.textContent = error.message;
        status.classList.add('error');
      } finally {
        select.disabled = false;
      }
    });

    const fecha = usuario.fechaCreacion ? new Date(usuario.fechaCreacion).toLocaleDateString('es-CL') : '—';
    return el('tr', {},
      el('td', {}, usuario.nombre),
      el('td', {}, usuario.correo),
      el('td', {}, [usuario.verificado ? 'Verificado' : 'Sin verificar', usuario.conGoogle ? ' · Google' : ''].join('')),
      el('td', {}, fecha),
      el('td', {}, select, ' ', status));
  }

  async function searchUsers(texto = '') {
    const list = document.getElementById('usuarios-lista');
    list.replaceChildren(el('p', {}, 'Buscando…'));
    try {
      const usuarios = await api(`/api/admin/usuarios?correo=${encodeURIComponent(texto)}`);
      list.replaceChildren(usuarios.length
        ? el('table', { class: 'users' },
          el('thead', {}, el('tr', {}, ['Nombre', 'Correo', 'Estado', 'Creado', 'Perfil'].map((t) => el('th', {}, t)))),
          el('tbody', {}, usuarios.map(userRow)))
        : el('p', {}, 'No hay usuarios con ese correo.'));
      if (usuarios.length === 50) list.append(el('p', { class: 'admin-hint' }, 'Se muestran los primeros 50. Escribe más del correo para acotar.'));
    } catch (error) {
      list.replaceChildren(el('p', { class: 'user-status error' }, `No se pudo buscar: ${error.message}`));
    }
  }

  document.getElementById('cambios-actualizar').addEventListener('click', loadChanges);
  document.getElementById('usuarios-buscar').addEventListener('submit', (event) => {
    event.preventDefault();
    searchUsers(event.target.elements.correo.value.trim());
  });

  loadChanges();
  searchUsers();
})();
