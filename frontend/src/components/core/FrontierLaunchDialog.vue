<script setup>
import { useTemplateRef } from 'vue'
import { RouterLink } from 'vue-router'
import { useFrontierLaunch } from '@/composables/core/useFrontierLaunch.js'

const dialog = useTemplateRef('dialog')
useFrontierLaunch(dialog)

function close() {
  dialog.value?.close()
}
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="frontier-launch"
      aria-labelledby="frontier-launch-title"
      aria-describedby="frontier-launch-description"
    >
      <header class="frontier-launch__hero">
        <button type="button" class="frontier-launch__close" aria-label="Закрыть" @click="close">×</button>
        <div class="frontier-launch__heading">
          <h2 id="frontier-launch-title">Война за хребет</h2>
          <p id="frontier-launch-description">
            Собери сквад, захватывай районы и удерживай дороги до штаба.
          </p>
        </div>
      </header>

      <div class="frontier-launch__body">
        <section aria-labelledby="frontier-launch-rules">
          <h3 id="frontier-launch-rules">Как играть</h3>
          <p>Выбери район или возьми задачу в операции. У тебя три приказа в день: разведай, займи или укрепи точку. Расчёт в 21:00 МСК.</p>
        </section>

        <section aria-labelledby="frontier-launch-rewards">
          <h3 id="frontier-launch-rewards">Призы победителям недели</h3>
          <div class="frontier-launch__prizes">
            <article>
              <span class="frontier-launch__emblem frontier-launch__emblem--commander" aria-hidden="true"></span>
              <div><small>7–13 декабря</small><strong>«Командир»</strong><p>Рамка, знамя и титул</p></div>
            </article>
            <article>
              <span class="frontier-launch__emblem frontier-launch__emblem--tank" aria-hidden="true"></span>
              <div><small>14–20 декабря</small><strong>«Танк»</strong><p>Легендарный питомец</p></div>
            </article>
          </div>
          <p class="frontier-launch__eligibility">Эксклюзивные награды получают игроки победившей фракции с хотя бы одним исполненным приказом за неделю.</p>
        </section>

        <footer class="frontier-launch__footer">
          <button type="button" class="frontier-launch__later" @click="close">Позже</button>
          <RouterLink class="frontier-launch__cta" to="/frontier" autofocus @click="close">Открыть кампанию <span aria-hidden="true">→</span></RouterLink>
        </footer>
      </div>
    </dialog>
  </Teleport>
</template>

<style>
.frontier-launch {
  --frontier-paper: #efdfb9;
  width: min(620px, calc(100% - 24px));
  max-height: calc(100dvh - 24px);
  padding: 0;
  border: 1px solid #53605e;
  border-radius: 12px;
  background: #20292e;
  color: #f3efe7;
  font: 15px/1.45 var(--font-body, system-ui, sans-serif);
}

.frontier-launch, .frontier-launch * { box-sizing: border-box; }
.frontier-launch::backdrop { background: #10191ddd; }
.frontier-launch h2, .frontier-launch h3, .frontier-launch p { margin: 0; }

.frontier-launch__hero {
  position: relative;
  min-height: 170px;
  display: flex;
  align-items: flex-end;
  padding: 24px;
  background: linear-gradient(90deg, #172127ec 0%, #172127b8 47%, #17212729 100%),
    url('/images/home/misty-mountains-640.webp') 61% 46% / cover no-repeat, #27363a;
  border-bottom: 1px solid #647266;
}

.frontier-launch__heading { max-width: 390px; padding-right: 28px; }
.frontier-launch__hero h2 {
  font: 750 clamp(22px, 5vw, 35px)/1.14 var(--font-display, system-ui, sans-serif);
  letter-spacing: -.035em;
}
.frontier-launch__hero p { margin-top: 8px; color: #dee4dd; }

.frontier-launch__close {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 40px;
  height: 40px;
  border: 1px solid #76817a;
  border-radius: 6px;
  background: #1c272c;
  color: #f3efe7;
  font: 23px/1 system-ui, sans-serif;
  cursor: pointer;
}

.frontier-launch__body { display: grid; gap: 16px; padding: 18px 24px 20px; }
.frontier-launch__body h3 { margin-bottom: 5px; font-size: 15px; }
.frontier-launch__body p { color: #cbd2cc; font-size: 14px; }

.frontier-launch__prizes { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.frontier-launch__prizes article {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px;
  min-width: 0;
  background: #293539;
  border: 1px solid #465651;
  border-radius: 6px;
}
.frontier-launch__prizes small, .frontier-launch__prizes strong { display: block; }
.frontier-launch__prizes small { color: #d3c5a5; font-size: 11px; }
.frontier-launch__prizes p { font-size: 12px; }

.frontier-launch__emblem { width: 36px; height: 36px; display: block; flex-shrink: 0; position: relative; }
.frontier-launch__emblem--commander {
  background: #c4a679;
  clip-path: polygon(4% 5%, 96% 5%, 96% 68%, 50% 98%, 4% 68%);
}
.frontier-launch__emblem--commander::before, .frontier-launch__emblem--commander::after {
  content: ''; position: absolute; inset: 3px; background: #344243; clip-path: inherit;
}
.frontier-launch__emblem--commander::after {
  inset: 10px 7px;
  background: #efdeb4;
  clip-path: polygon(0 42%, 50% 0, 100% 42%, 100% 73%, 50% 31%, 0 73%);
}
.frontier-launch__emblem--tank::before {
  content: ''; position: absolute; inset: 4px 1px;
  background: linear-gradient(#e1af80 0 13%, #a9b382 14% 64%, #55624a 65% 81%, #171f21 82%);
  clip-path: polygon(29% 42%, 29% 1%, 55% 1%, 49% 18%, 35% 18%, 35% 36%, 65% 36%, 65% 43%, 100% 43%, 100% 56%, 74% 56%, 91% 70%, 91% 91%, 80% 100%, 12% 100%, 2% 91%, 2% 70%, 18% 55%, 18% 42%);
}
.frontier-launch__emblem--tank::after {
  content: ''; position: absolute; top: 20px; left: 10px; width: 3px; height: 3px;
  background: #f8deae; box-shadow: 6px 0 #f8deae, 0 8px #839165, 6px 8px #839165, 12px 8px #839165;
}

.frontier-launch__body p.frontier-launch__eligibility { margin-top: 8px; font-size: 12px; }
.frontier-launch__footer { display: flex; justify-content: flex-end; align-items: center; gap: 8px; flex-wrap: wrap; }
.frontier-launch__cta, .frontier-launch__later {
  display: inline-flex; align-items: center; gap: 8px; min-height: 42px; padding: 7px 12px;
  border: 1px solid transparent; border-radius: 6px; font: inherit; text-decoration: none; cursor: pointer;
}
.frontier-launch__later { background: transparent; color: #d3dad3; border-color: #50605a; }
.frontier-launch__cta { background: var(--frontier-paper); color: #28251c; font-weight: 720; }
.frontier-launch__cta:hover { background: #fff0c9; }
.frontier-launch__later:hover, .frontier-launch__close:hover { background: #35423e; }
.frontier-launch :is(button, a):focus-visible { outline: 2px solid #fff1ca; outline-offset: 3px; }

@media (max-width: 490px) {
  .frontier-launch__hero { min-height: 126px; padding: 15px; }
  .frontier-launch__body { padding: 14px 15px; gap: 11px; }
  .frontier-launch__prizes article { gap: 6px; padding: 7px; }
  .frontier-launch__emblem { width: 29px; height: 29px; }
  .frontier-launch__prizes strong { font-size: 14px; }
}
</style>
