export function getSpeechRecognitionError(errorCode) {
  const errors = {
    'no-speech': '未检测到语音输入',
    aborted: '语音识别被中止',
    'audio-capture': '麦克风采集失败',
    network: '网络错误',
    'not-allowed': '麦克风权限被拒绝',
    'service-not-allowed': '浏览器不支持语音识别',
    'bad-grammar': '语法错误',
    'language-not-supported': '不支持的语言',
  }
  return errors[errorCode] || `未知错误 (${errorCode})`
}
