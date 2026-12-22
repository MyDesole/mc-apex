import {describe,it,expect} from 'vitest'
import {mount} from '@vue/test-utils'
import {existsSync,readFileSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
import {gameSceneArt,gameRoomArt} from '../game/echo/gameSceneArt.js'
import EchoGameStage from '../game/echo/EchoGameStage.vue'
describe('Dialogue backgrounds',()=>{
 it('uses full sized art for every narrative background and fallback',()=>{
 const inputs=[{},...['letters','bowl','evacuation','threshold','escape','wheel','light','release','guardian','guardian-rest'].map(film=>({film})),...['naya','mart','ivar','lika','tessa','ruta','bran','renar','vel','mira','oren','sava','collector'].map(actor=>({actor})),...['village','archive','prison','rift','forge','mill'].map(art=>({art}))]
 for(const input of inputs){const path=gameSceneArt(input);expect(path).toMatch(/-edition\.webp$/);const file=fileURLToPath(new URL('../../public'+path,import.meta.url));expect(existsSync(file),path).toBe(true);expect(readFileSync(file).length).toBeGreaterThan(1000)}
 })
 it('keeps conversations in their actual room when speakers or shots change',()=>{
 for(const actor of ['lika','mart','vel',undefined])expect(gameSceneArt({place:'museum',actor})).toBe(gameRoomArt('museum'))
 expect(gameSceneArt({actor:'lika'})).toContain('shelter-edition.webp')
 expect(gameSceneArt({film:'letters',actor:'lika',place:'museum'})).toContain('post-edition.webp')
 })
 it('updates the displayed background when the room changes',async()=>{
 const w=mount(EchoGameStage,{props:{place:'pets',actor:'lika'},global:{stubs:{EchoPortrait:true,Transition:false}}})
 expect(w.get('img').attributes('src')).toBe(gameRoomArt('pets'))
 await w.setProps({place:'museum',actor:'mart'})
 expect(w.findAll('img').at(-1).attributes('src')).toBe(gameRoomArt('museum'))
 w.unmount()
 })
})
