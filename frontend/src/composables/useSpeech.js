/**
 * Web Speech API composable
 * - 语音识别 (SpeechRecognition) 用于用户说话转文字
 */
import { ref } from 'vue'
import { getSpeechRecognitionError } from '@/utils/SpeechRecognitionError'
export function useSpeech() {
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!SpeechRecognition) {
    console.warn('当前浏览器不支持 Web Speech API')
    return {
      startRecognition: () => {
        console.warn('语音识别功能不可用')
      },
    }
  }
  const recognition = new SpeechRecognition()
  const isListening = ref(false)
  const inputValue = ref('')
  recognition.lang = 'zh-CN'
  recognition.interimResults = true
  recognition.continuous = true
  // 开始语音识别
  function startRecognition() {
    if (isListening.value) return
    recognition.onresult = (event) => {
      const results = event.results[0][0].transcript
      inputValue.value = results
      console.log('识别结果：', results)
    }
    recognition.onerror = (event) => {
      const errorMessage = getSpeechRecognitionError(event.error)
      alert('语音识别错误：' + errorMessage)
      inputValue.value += '[识别失败]'
      console.log('识别错误：', event.error)
      isListening.value = false
    }
    recognition.onend = () => {
      isListening.value = false
    }
    try {
      recognition.start()
      isListening.value = true
    } catch (error) {
      alert('启动语音识别失败：' + error.message)
      isListening.value = false
    }
  }
  //   停止语音识别
  function stopRecognition() {
    recognition.stop()
    isListening.value = false
  }
  return {
    inputValue,
    isListening,
    startRecognition,
    stopRecognition,
  }
}
