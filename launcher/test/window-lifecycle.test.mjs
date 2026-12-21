import {test} from 'node:test';
import assert from 'node:assert/strict';
import {EventEmitter} from 'node:events';
import {createRequire} from 'node:module';
const {bindMainWindow}=createRequire(import.meta.url)('../electron/window-lifecycle.cjs');
test('closing the main window quits even while auxiliary windows remain',()=>{
  const window=new EventEmitter();let quit=0;
  bindMainWindow({window,app:{quit:()=>quit++},isGameRunning:()=>false});
  window.emit('close',{preventDefault:()=>assert.fail('must close')});window.emit('closed');
  assert.equal(quit,1);
});
test('closing during a game minimizes and preserves the game process',()=>{
  const window=new EventEmitter();let prevented=0,minimized=0,quit=0;
  window.minimize=()=>minimized++;
  bindMainWindow({window,app:{quit:()=>quit++},isGameRunning:()=>true});
  window.emit('close',{preventDefault:()=>prevented++});
  assert.equal(prevented,1);assert.equal(minimized,1);assert.equal(quit,0);
});
