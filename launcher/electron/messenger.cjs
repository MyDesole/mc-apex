const { ORIGIN } = require('./social.cjs');

const routeFor = id => Number.isSafeInteger(id) && id > 0 ? '/messages/' + id : '/messages';
function isMessagePage(value) {
  try {
    const url = new URL(value);
    return url.origin === ORIGIN && /^\/messages(?:\/[1-9]\d*)?\/?$/.test(url.pathname);
  } catch {
    return false;
  }
}

function createMessenger({ WebContentsView, window, session, shell, requestMicrophone, onError }) {
  let view, target, pending, approvedMic = false, microphonePrompt;
  function show(bounds, destination) {
    if (!bounds) {
      view?.setVisible(false);
      return;
    }
    const { width, height } = window.getContentBounds();
    const x = Math.max(0, Math.min(width, Math.round(bounds.x)));
    const y = Math.max(0, Math.min(height, Math.round(bounds.y)));
    const w = Math.min(width - x, Math.round(bounds.width));
    const h = Math.min(height - y, Math.round(bounds.height));
    if (![x, y, w, h].every(Number.isFinite) || w < 1 || h < 1) return;
    if (!view) {
      view = new WebContentsView({
        webPreferences: { session, contextIsolation: true, sandbox: true, nodeIntegration: false },
      });
      const contents = view.webContents;
      view.setBackgroundColor('#100f16');
      contents.setUserAgent(contents.getUserAgent() + ' APEXMessenger/1');
      contents.setWindowOpenHandler(({ url }) => {
        if (isMessagePage(url)) contents.loadURL(url).catch(onError);
        else if (url.startsWith('https://')) shell.openExternal(url).catch(onError);
        return { action: 'deny' };
      });
      contents.on('will-navigate', (event, url) => {
        if (isMessagePage(url)) return;
        event.preventDefault();
        if (url.startsWith('https://')) shell.openExternal(url).catch(onError);
      });
      contents.on('will-redirect', (event, url) => {
        if (!isMessagePage(url)) event.preventDefault();
      });
      contents.on('render-process-gone', () => {
        close();
        onError();
      });
      window.contentView.addChildView(view);
    }
    view.setBounds({ x, y, width: w, height: h });
    const path = routeFor(destination?.id);
    const key = destination?.key ?? 0;
    if (target === key) {
      if (!pending) view.setVisible(true);
      return;
    }
    target = key;
    view.setVisible(false);
    const opening = view;
    pending = opening.webContents.loadURL(ORIGIN + path);
    pending.then(() => {
      if (view === opening && target === key) {
        pending = null;
        opening.setVisible(visible);
      }
    }).catch(error => {
      if (view === opening && target === key) {
        close();
        onError(error);
      }
    });
  }
  let visible = false;
  function close() {
    if (!view) return;
    const closing = view;
    view = undefined;
    target = undefined;
    pending = undefined;
    visible = false;
    approvedMic = false;
    microphonePrompt = undefined;
    if (!window.isDestroyed()) window.contentView.removeChildView(closing);
    if (!closing.webContents.isDestroyed()) closing.webContents.close();
  }
  window.once('closed', close);
  function isActiveChat(contents, origin, mainFrame) {
    if (!contents || view?.webContents !== contents || !view.getVisible() || !window.isFocused() || !mainFrame) return false;
    try {
      return new URL(origin).origin === ORIGIN && isMessagePage(contents.getURL());
    } catch {
      return false;
    }
  }
  return {
    show(bounds, destination) {
      visible = Boolean(bounds);
      show(bounds, destination);
    },
    close,
    checkPermission(contents, permission, origin, details) {
      if (!isActiveChat(contents, origin, details.isMainFrame)) return false;
      return permission === 'clipboard-sanitized-write'
        || (permission === 'media' && approvedMic && details.mediaType === 'audio');
    },
    async requestPermission(contents, permission, details) {
      if (!isActiveChat(contents, details.requestingUrl, details.isMainFrame)) return false;
      if (permission === 'clipboard-sanitized-write') return true;
      if (permission !== 'media' || details.mediaTypes?.length !== 1 || details.mediaTypes[0] !== 'audio') return false;
      if (!approvedMic) {
        const request = microphonePrompt ??= requestMicrophone();
        const allowed = await request;
        if (microphonePrompt === request) microphonePrompt = undefined;
        if (!allowed || !isActiveChat(contents, details.requestingUrl, details.isMainFrame)) return false;
        approvedMic = true;
      }
      return true;
    },
  };
}

module.exports = { createMessenger, isMessagePage };
