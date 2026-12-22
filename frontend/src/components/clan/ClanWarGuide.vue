<script setup>
import { ref, useId } from 'vue'
import { RouterLink } from 'vue-router'

const dialog = ref(null)
const titleId = useId()
</script>

<template>
  <button type="button" class="war-guide-button" @click="dialog?.showModal()">
    Как проходит КВ
  </button>

  <Teleport to="body">
    <dialog
      ref="dialog"
      class="war-guide"
      :aria-labelledby="titleId"
      @click.self="dialog?.close()"
    >
      <div class="war-guide-content">
        <header>
          <h2 :id="titleId">Как проходит КВ</h2>
          <button type="button" class="war-guide-close" aria-label="Закрыть" @click="dialog?.close()">×</button>
        </header>

        <ol>
          <li><strong>Вызов на сайте.</strong> Руководство одного клана отправляет вызов, второе его принимает.</li>
          <li><strong>Сбор в Minecraft.</strong> Открой <code>/cw</code>, выбери войну и нажми «Я готов». Для BedWars можно задать число побед через <code>/cw rules</code>.</li>
          <li><strong>Старт и просмотр.</strong> Когда обе стороны собраны и карта свободна, сервер запускает раунд. Зрители подключаются по кнопке в чате или через <code>/cw watch</code>.</li>
          <li><strong>Итог на сайте.</strong> После серии сервер записывает счёт и сыгравшие составы.</li>
        </ol>

        <p class="war-guide-note">
          Для участия нужны тир-тест и 7 полных дней в клане. Если требуется исключение,
          <RouterLink to="/support" @click="dialog?.close()">обратись в поддержку</RouterLink>.
        </p>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped src="./ClanWarGuide.css"></style>
