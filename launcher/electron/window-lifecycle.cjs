// Auxiliary music/recording windows must not keep an invisible launcher alive.
function bindMainWindow({window, app, isGameRunning}) {
  window.on('close', event => {
    if (isGameRunning()) { event.preventDefault(); window.minimize(); }
  });
  window.once('closed', () => { if (!isGameRunning()) app.quit(); });
}
module.exports = {bindMainWindow};
