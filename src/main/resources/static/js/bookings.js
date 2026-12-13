// Mis reservas: las de la cuenta en sesión.
import { api } from './api.js';
import { loginRequired } from './auth.js';
import { session } from './store.js';
import { formatDate, h, money } from './util.js';

const STATES = {
  PENDIENTE_PAGO: 'Pendiente de pago',
  CONFIRMADA: 'Confirmada',
  CANCELADA: 'Cancelada',
  COMPLETADA: 'Completada',
  REEMBOLSADA: 'Reembolsada',
};

export const bookingState = (state) => STATES[state] || state;

function bookingRow(booking) {
  const when = [formatDate(booking.fechaEvento), booking.horaEvento && `${booking.horaEvento.slice(0, 5)} hrs`];
  return h('article', { class: 'booking-row' },
    h('div', {},
      h('h3', {}, [booking.artista, booking.paquete].filter(Boolean).join(' — ')),
      h('p', {}, when.filter(Boolean).join(' · ')),
      h('p', {}, `Folio ${booking.folio} · ${money(booking.total)}`)),
    h('span', { class: 'status-pill' }, bookingState(booking.estado)));
}

let loadedFor = null;

/** Se llama al entrar a #/reservas y cuando cambia la sesión. */
export async function renderBookings() {
  const results = document.getElementById('bookings-results');
  const required = loginRequired('Ingresa para ver tus reservas.');
  if (required) {
    loadedFor = null;
    return results.replaceChildren(required);
  }

  const message = (text) => results.replaceChildren(h('p', { class: 'state' }, text));
  const userId = session.user.id;
  loadedFor = userId;
  message('Cargando tus reservas…');
  try {
    const bookings = await api.misReservas();
    if (loadedFor !== userId) return;
    if (bookings.length) results.replaceChildren(...bookings.map(bookingRow));
    else results.replaceChildren(
      h('p', { class: 'state' }, 'Aún no tienes reservas. '),
      h('a', { class: 'secondary', href: '#/' }, 'Explorar shows'));
  } catch (error) {
    message(`No pudimos cargar tus reservas: ${error.message}`);
  }
}
