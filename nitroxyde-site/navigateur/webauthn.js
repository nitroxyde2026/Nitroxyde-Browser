// Clés d'accès (passkeys / WebAuthn) : beaucoup de sites (Discord, Google, ChatGPT, Microsoft…) interrogent les clés d'accès
// en arrière-plan dès qu'une page de connexion s'affiche. Chrome gère ça discrètement ; Electron, lui, ouvre à chaque fois la
// fenêtre « Sécurité Windows / clé d'accès ». Ce script, injecté avant les scripts du site, ne laisse passer que les demandes
// faites juste après un clic de l'utilisateur (« Se connecter avec une clé d'accès ») : plus aucune fenêtre surprise.
const { contextBridge } = require('electron');
if (/^https?:$/.test(location.protocol)) {
  try {
    contextBridge.executeInMainWorld({
      func: () => {
 const c = navigator.credentials, PKC = window.PublicKeyCredential;
 if (!c || !PKC || c.__nx) return;
 const notAllowed = () => Promise.reject(new DOMException('The operation either timed out or was not allowed.', 'NotAllowedError'));
        const clicked = () => !!(navigator.userActivation && navigator.userActivation.isActive);
        const wrap = orig => function (o) {
   if (o && o.publicKey) {
     // Suggestion automatique (« mediation: conditional ») : on reste en attente sans rien afficher, et on respecte l'annulation du site
     if (o.mediation === 'conditional') return new Promise((_, no) => o.signal?.addEventListener('abort', () => no(o.signal.reason ?? new DOMException('Aborted', 'AbortError')), { once: true }));
     if (!clicked()) return notAllowed();   // demande sans clic : refusée comme si l'utilisateur avait annulé
   }
          return orig.call(this, o);
 };
        const proto = Object.getPrototypeOf(c);
        for (const k of ['get', 'create']) { const f = proto[k]; if (typeof f === 'function') Object.defineProperty(proto, k, { value: wrap(f), writable: true, configurable: true }); }
        // Les sites ne proposent plus d'eux-mêmes « créer une clé d'accès » ni la saisie automatique de passkeys
        try { PKC.isConditionalMediationAvailable = () => Promise.resolve(false); } catch {}
 try { PKC.isUserVerifyingPlatformAuthenticatorAvailable = () => Promise.resolve(false); } catch {}
        try { Object.defineProperty(c, '__nx', { value: true }); } catch {}
      },
    });
  } catch {}
}
