// Jeu d'icônes de l'interface : traits fins (24×24), couleur du thème (currentColor). Aucun emoji dans l'interface.
// nxIcon('nom') → élément <svg class="nxi"> ; NXI['nom'] → contenu SVG brut.
const NXI = {
  back: '<path d="M15 5l-7 7 7 7"/>',
  forward: '<path d="M9 5l7 7-7 7"/>',
  reload: '<path d="M19.5 12a7.5 7.5 0 1 1-2.2-5.3"/><path d="M19.5 4.5v4h-4"/>',
  home: '<path d="M4 11.2 12 4.5l8 6.7"/><path d="M6.2 9.5V19.5h4.3v-5h3v5h4.3V9.5"/>',
  shield: '<path d="M12 2.8 4.5 5.6v5.6c0 4.6 3.1 8.6 7.5 10 4.4-1.4 7.5-5.4 7.5-10V5.6z"/>',
  sparkle: '<path d="M12 3.5c.6 4.3 2.4 6.3 6.5 7-4.1.7-5.9 2.7-6.5 7-.6-4.3-2.4-6.3-6.5-7 4.1-.7 5.9-2.7 6.5-7z"/><path d="M18.5 3v3M17 4.5h3"/>',
  star: '<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"/>',
  menu: '<path d="M4.5 7h15M4.5 12h15M4.5 17h15"/>',
  close: '<path d="M7 7l10 10M17 7 7 17"/>',
  up: '<path d="M6 14.5l6-6 6 6"/>', down: '<path d="M6 9.5l6 6 6-6"/>',
  music: '<path d="M9 17.5V6l10-2v11.5"/><circle cx="6.5" cy="17.5" r="2.5"/><circle cx="16.5" cy="15.5" r="2.5"/>',
  notes: '<path d="M6 3.5h9l3.5 3.5v13.5H6z"/><path d="M14.5 3.5V7.5h4M9 11.5h6.5M9 15h6.5"/>',
  calc: '<rect x="5.5" y="3.5" width="13" height="17" rx="2"/><path d="M8.5 7.5h7M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 15.5h.01M12 15.5h.01M15.5 15.5h.01"/>',
  translate: '<path d="M4 6h9M8.5 4v2M6 6c.8 3.4 3.3 5.9 6 7"/><path d="M11 6c-.8 3.6-3.4 6.4-6.5 7.5"/><path d="M12.5 20l4-9.5 4 9.5M14 17h5"/>',
  download: '<path d="M12 4v11m-4.5-4.5L12 15l4.5-4.5M5 19.5h14"/>',
  pip: '<rect x="3.5" y="5" width="17" height="14" rx="2"/><rect x="12" y="12" width="6" height="4.5" rx="1" fill="currentColor"/>',
  speaker: '<path d="M4 9.5h3.5L12 6v12l-4.5-3.5H4z"/><path d="M15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"/>',
  mute: '<path d="M4 9.5h3.5L12 6v12l-4.5-3.5H4z"/><path d="M16 9.5l5 5M21 9.5l-5 5"/>',
  edit: '<path d="M14.5 5.5l4 4L8.5 19.5H4.5v-4z"/><path d="M12.5 7.5l4 4"/>',
  film: '<rect x="3.5" y="5" width="17" height="14" rx="2"/><path d="M7.5 5v14M16.5 5v14M3.5 9.5h4M3.5 14.5h4M16.5 9.5h4M16.5 14.5h4"/>',
  info: '<circle cx="12" cy="12" r="8.5"/><path d="M12 11v5.5M12 7.8h.01"/>',
  warn: '<path d="M12 4 3.5 19h17z"/><path d="M12 10v4.5M12 17h.01"/>',
  check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
  crash: '<path d="M12 3.5v4M12 16.5v4M3.5 12h4M16.5 12h4M6 6l2.8 2.8M15.2 15.2 18 18M18 6l-2.8 2.8M8.8 15.2 6 18"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  key: '<circle cx="8" cy="15" r="4"/><path d="m10.9 12.1 8.6-8.6m-3 3 2.5 2.5m-5-.5 2 2"/>',
  clean: '<path d="M14.5 3.5l-3 7"/><path d="M6.5 11.5h10l1.5 9H5z"/><path d="M9 15.5v5M13 15.5v5"/>',
  update: '<path d="M12 20V9m-4.5 4.5L12 9l4.5 4.5M5 4.5h14"/>',
  gamepad: '<path d="M7.5 8h9a4 4 0 0 1 3.9 4.9l-.9 3.7a2.4 2.4 0 0 1-4.2.9L13.6 16h-3.2l-1.7 1.5a2.4 2.4 0 0 1-4.2-.9l-.9-3.7A4 4 0 0 1 7.5 8z"/><path d="M8 11v3M6.5 12.5h3M15.5 11.5h.01M17 13.5h.01"/>',
  globe: '<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.4 2.4 3.5 5.2 3.5 8.5s-1.1 6.1-3.5 8.5c-2.4-2.4-3.5-5.2-3.5-8.5S9.6 5.9 12 3.5z"/>',
  camera: '<path d="M4 8.5h3.5L9 6h6l1.5 2.5H20V18.5H4z"/><circle cx="12" cy="13" r="3.2"/>',
  book: '<path d="M12 6.5c-2-1.5-4.8-2-8-1.5v13c3.2-.5 6 0 8 1.5 2-1.5 4.8-2 8-1.5v-13c-3.2-.5-6 0-8 1.5zM12 6.5v13"/>',
  save: '<path d="M5 4.5h11l3 3V19.5H5z"/><path d="M8 4.5v4.5h7V4.5M8 19.5v-6h8v6"/>',
  resize: '<path d="M4 12h16M7.5 8.5 4 12l3.5 3.5M16.5 8.5 20 12l-3.5 3.5"/>',
  pin: '<path d="M12 21s6.5-6.1 6.5-11a6.5 6.5 0 0 0-13 0c0 4.9 6.5 11 6.5 11z"/><circle cx="12" cy="10" r="2.3"/>',
  bell: '<path d="M6.5 16.5V11a5.5 5.5 0 0 1 11 0v5.5l1.5 2h-14z"/><path d="M10 20.5h4"/>',
  video: '<rect x="3.5" y="6.5" width="12" height="11" rx="2"/><path d="M15.5 10.5l5-3v9l-5-3"/>',
  midi: '<rect x="3.5" y="5.5" width="17" height="13" rx="1.5"/><path d="M8 5.5v8M12 5.5v8M16 5.5v8M8 13.5v5M12 13.5v5M16 13.5v5"/>',
  clipboard: '<rect x="5.5" y="5" width="13" height="15.5" rx="2"/><path d="M9 5V3.5h6V5M8.5 10.5h7M8.5 14h7"/>',
  screen: '<rect x="3.5" y="4.5" width="17" height="11.5" rx="1.5"/><path d="M9 20h6M12 16v4"/>',
  briefcase: '<rect x="3.5" y="7.5" width="17" height="12" rx="2"/><path d="M9 7.5V5h6v2.5M3.5 12.5h17"/>',
  school: '<path d="M2.5 9.5 12 5l9.5 4.5L12 14z"/><path d="M6.5 11.5v4.5c3.4 2 7.6 2 11 0v-4.5M21.5 9.5v5"/>',
  gear: '<circle cx="12" cy="12" r="3"/><path d="M12 3.5v2.3M12 18.2v2.3M3.5 12h2.3M18.2 12h2.3M6 6l1.6 1.6M16.4 16.4 18 18M18 6l-1.6 1.6M7.6 16.4 6 18"/>',
  eye: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
  play: '<path d="M8 5.5v13l10.5-6.5z" fill="currentColor" stroke="none"/>',
  pause: '<path d="M7.5 5.5h3v13h-3zM13.5 5.5h3v13h-3z" fill="currentColor" stroke="none"/>',
  next: '<path d="M6 6v12l8.5-6zM17.5 6v12"/>',
  repeat: '<path d="M5 11V9.5A2.5 2.5 0 0 1 7.5 7H19m0 0-2.5-2.5M19 7l-2.5 2.5M19 13v1.5a2.5 2.5 0 0 1-2.5 2.5H5m0 0 2.5 2.5M5 17l2.5-2.5"/>',
  // Météo
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M18.7 5.3l-1.4 1.4M6.7 17.3l-1.4 1.4"/>',
  partly: '<path d="M8.5 4v1.3M3.9 8.5h1.3M5.3 5.3l.9.9M12.8 5.3l-.9.9"/><path d="M6.4 11.2A3.3 3.3 0 1 1 11.8 7.6"/><path d="M8 19.5h9a3.5 3.5 0 0 0 .4-7A5 5 0 0 0 8 13.2a3.2 3.2 0 0 0 0 6.3z"/>',
  cloud: '<path d="M7 18.5h10.5a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 18.5z"/>',
  fog: '<path d="M7 13.5h10.5a3.5 3.5 0 0 0 .4-7 5.5 5.5 0 0 0-10.5 1.4A2.8 2.8 0 0 0 7 13.5z"/><path d="M4.5 17h15M6.5 20h11"/>',
  drizzle: '<path d="M7 14.5h10.5a3.5 3.5 0 0 0 .4-7 5.5 5.5 0 0 0-10.5 1.4A2.8 2.8 0 0 0 7 14.5z"/><path d="M9 17.5v1M12.5 17.5v1M16 17.5v1"/>',
  rain: '<path d="M7 13.5h10.5a3.5 3.5 0 0 0 .4-7 5.5 5.5 0 0 0-10.5 1.4A2.8 2.8 0 0 0 7 13.5z"/><path d="M8.5 16l-1 3M12.5 16l-1 3M16.5 16l-1 3"/>',
  snow: '<path d="M7 13.5h10.5a3.5 3.5 0 0 0 .4-7 5.5 5.5 0 0 0-10.5 1.4A2.8 2.8 0 0 0 7 13.5z"/><path d="M8.5 17h.01M12 18.5h.01M15.5 17h.01M10 20.5h.01M14 20.5h.01"/>',
  storm: '<path d="M7 13.5h10.5a3.5 3.5 0 0 0 .4-7 5.5 5.5 0 0 0-10.5 1.4A2.8 2.8 0 0 0 7 13.5z"/><path d="M12.5 14.5l-2 3.5h3l-2 3.5"/>',
};
function nxIcon(name, cls = '') {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 24 24');
  s.setAttribute('class', 'nxi' + (cls ? ' ' + cls : ''));
  s.setAttribute('aria-hidden', 'true');
  s.innerHTML = NXI[name] || NXI.info;
  return s;
}
// Anciennes icônes (emoji) envoyées par le processus principal → icône du jeu
const NXI_FROM = { '💥': 'crash', '⏳': 'clock', '🔑': 'key', '🧹': 'clean', '⬇': 'download', '⚠': 'warn', '⬆': 'update', '✔': 'check', '🎮': 'gamepad', '🌐': 'globe',
  '📸': 'camera', '📖': 'book', '🛡': 'shield', '✎': 'edit', '💾': 'save', '↔': 'resize', 'ℹ': 'info', '📍': 'pin', '🔔': 'bell', '🎥': 'video', '🎹': 'midi', '📋': 'clipboard', '🖥': 'screen' };
const nxIconOf = v => (NXI[v] ? v : NXI_FROM[v] || NXI_FROM[String(v || '').replace(/\uFE0F/g, '')] || 'info');
