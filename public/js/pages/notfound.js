import { h, clear, icon } from '../util.js';
import { emptyState } from '../components.js';

export default function notfound({ view, setTitle }) {
  setTitle('Not found');
  clear(view).append(emptyState({
    icon: 'warning',
    title: 'This page isn’t available',
    text: 'The link may be broken or the page may have been removed.',
    actions: [h('a', { class: 'btn primary', href: '/' }, icon('home', 's'), 'Go home')],
  }));
}
