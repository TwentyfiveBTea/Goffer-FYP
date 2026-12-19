<script setup>
import { ref } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import { ElMessage } from 'element-plus'

const currentSrc = ref(originalSrc)
const voiceSrc = ref(normalVoiceSrc)
const isActive = ref(false)
const isListening = ref(false)
const { startRecognition, stopRecognition, inputValue } = useSpeech()
//语音输入
const gotoVoiceRecognition = () => {
  if (!isListening.value) {
    startRecognition()
    voiceSrc.value = activeVoiceSrc
    console.log('语音识别已启动')
    isListening.value = true
    ElMessage.success('正在录音...')
  } else {
    stopRecognition()
    voiceSrc.value = normalVoiceSrc
    console.log('语音识别已停止')
    isListening.value = false
    ElMessage.primary('停止录音')
  }
}
// 输入框的边框效果
function gotoClickInput() {
  isActive.value = true
  setTimeout(() => {
    isActive.value = false
  }, 2000)
}
</script>
<template>
  <div class="textInput">
    <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
      <textarea
        v-model="inputValue"
        class="chat-input"
        placeholder="或输入偏好..."
        @keydown.enter.prevent="sendMessage()"
      ></textarea>

      <button
        class="bt-voice"
        @click="gotoVoiceRecognition"
        :class="{ active: isListening }"
        :title="isListening ? ' 停止语音 ' : '语音输入'"
      >
        <img :src="voiceSrc" />
      </button>
      <button class="bt-send">
        <img
          ref="sendIcon"
          :src="currentSrc"
          @mouseover="currentSrc = hoverSrc"
          @mouseout="currentSrc = originalSrc"
          @click="handleClick"
        />
      </button>
    </div>
    <!-- <div class="voice-toolbar">
      <button class="voice-action" type="button" @click="triggerAsrUpload">上传语音转文字</button>
      <button class="voice-action" type="button" @click="playLatestAiReply">朗读最新AI回复</button>
      <span v-if="isSpeaking" class="speaking-hint" aria-live="polite">正在朗读…</span>
    </div> -->
    <input
      ref="asrInputRef"
      type="file"
      accept="audio/*"
      style="display: none"
      @change="handleAsrFileChange"
    />
    <!-- <div class="voice-toolbar">
    <label class="tts-toggle">
      <input v-model="autoTTS" type="checkbox" />
      <span @click="test">ai回复自动朗读</span>
    </label>
    <span v-if="isSpeaking" class="speaking-hint" aria-live="polite">正在朗读…</span>
  </div> -->
  </div>
</template>
<style lang="less" scoped>
.textInput {
  width: 800px;
}
.chat-input-wrap {
  box-sizing: border-box;
  display: flex;
  align-items: center;
  width: 800px;
  height: 50px;
  border: 1px solid gainsboro;
  border-radius: 10px;
  .chat-input {
    margin-left: 20px;
    padding-top: 10px;
    width: 85%;
    height: 30px;
    border: none;
    scrollbar-width: none;
    resize: none;
    font-size: 16px;
  }
  .chat-input:focus {
    outline: none;
  }
  .bt-voice {
    background: none;
    margin-left: 20px;
    border: none;
    cursor: pointer;
    img {
      width: 20px;
      height: 30%;
    }
  }
  .bt-send {
    background: none;
    margin-left: 20px;
    margin-right: 20px;
    border: none;
    cursor: pointer;
    img {
      width: 20px;
      height: 30%;
    }
  }
}
.active-border {
  border: 2px solid rgb(33, 105, 235);
}
.voice-toolbar {
  display: flex;
  align-items: center;
  margin-top: 10px;
  height: 20px;
  color: rgb(111, 108, 107);
  span {
    margin-left: 5px;
    font-size: 14px;
  }
}
</style>
