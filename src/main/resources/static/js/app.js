// Arranque y navegación:
// #/, #/artista/{slug}, #/publicar, #/reservas, #/favoritos,
// #/ingresar, #/registro, #/recuperar, #/restablecer/{token}, #/verificar/{token}, #/cuenta, #/mi-show
import { renderArtist } from './artist.js';
import { renderAccount, renderLogin, renderRecover, renderRegister, renderReset, renderVerify } from './auth.js';
import { initBanner, setFeatured } from './banner.js';
import { renderBookings } from './bookings.js';
import { initCatalog, renderCatalog, renderFavorites } from './catalog.js';
import { enableDragScroll } from './drag-scroll.js';
import { initMiShow, renderMiShow } from './mishow.js';
import { initPublish, renderPublish } from './publish.js';
import { loadArtists, loadSession, onSessionChange, session, store } from './store.js';

const VIEWS = ['inicio', 'artista', 'publicar', 'reservas', 'favoritos',
  'ingresar', 'registro', 'recuperar', 'restablecer', 'verificar', 'cuenta', 'mi-show'];

// Vistas que cambian según haya o no sesión.
const SESSION_VIEWS = ['artista', 'publicar', 'reservas', 'ingresar', 'registro', 'cuenta', 'mi-show'];

function currentRoute() {
  const [path, queryString = ''] = location.hash.replace(/^#/, '').split('?');
  const [, name = '', param = ''] = path.split('/');
  const view = VIEWS.includes(name) ? name : 'inicio';
  const query = Object.fromEntries(new URLSearchParams(queryString));
  try {
    return { view, param: decodeURIComponent(param), query };
  } catch {
    return { view, param: '', query };
  }
}

const content = (id) => document.getElementById(`${id}-content`);

function showRoute() {
  const { view, param, query } = currentRoute();
  for (const name of VIEWS) document.getElementById(`view-${name}`).hidden = name !== view;

  const tab = view === 'artista' ? 'inicio' : view;
  for (const link of document.querySelectorAll('.tab')) {
    if (link.dataset.view === tab) link.setAttribute('aria-current', 'page');
    else link.removeAttribute('aria-current');
  }

  const renderers = {
    artista: () => renderArtist(param),
    favoritos: renderFavorites,
    publicar: renderPublish,
    reservas: renderBookings,
    ingresar: () => renderLogin(content('ingresar'), query),
    registro: () => renderRegister(content('registro')),
    recuperar: () => renderRecover(content('recuperar')),
    restablecer: () => renderReset(content('restablecer'), param),
    verificar: () => renderVerify(content('verificar'), param),
    cuenta: () => renderAccount(content('cuenta')),
    'mi-show': renderMiShow,
  };
  renderers[view]?.();
}

function updateAccountLink() {
  const link = document.getElementById('account-link');
  const user = session.user;
  link.href = user ? '#/cuenta' : '#/ingresar';
  link.textContent = user ? user.nombre.split(' ')[0] : 'Ingresar';
  link.title = user ? `Mi cuenta (${user.correo})` : 'Ingresar o crear cuenta';
}

async function refresh() {
  const loading = loadArtists();
  renderCatalog();
  await loading;
  renderCatalog();
  setFeatured(store.artists);
  if (['artista', 'favoritos'].includes(currentRoute().view)) showRoute();
}

initBanner();
initCatalog(refresh);
initPublish();
initMiShow(refresh);
enableDragScroll();

onSessionChange(() => {
  updateAccountLink();
  if (SESSION_VIEWS.includes(currentRoute().view)) showRoute();
});

window.addEventListener('hashchange', () => {
  showRoute();
  window.scrollTo(0, 0);
  document.querySelector('.view:not([hidden]) .view-title')?.focus({ preventScroll: true });
});

showRoute();
refresh();
loadSession();
