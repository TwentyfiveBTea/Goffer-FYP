import request from '@/utils/request'

//语音转文本接口
export const speechToText = (file) => {
  const formData = new FormData()
  if (file) {
    formData.append('file', file)
  }
  return request.post('/interview/asr', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}

//文本转语音接口
export const textToSpeech = (text) => request.post('/interview/tts', { text })
