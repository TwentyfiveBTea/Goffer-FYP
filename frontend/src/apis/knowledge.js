import adminRequest from '@/utils/adminRequest'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理端 Markdown 文档预览与草稿接口
 */
const path = '/knowledge/documents'
const timeout = 60000

export const jobs = { FRONTEND: '前端', BACKEND: '后端', COMMON: '通用' }

export function listDocuments() {
  return adminRequest.get(path)
}

export function getDocument(id) {
  return adminRequest.get(path + '/' + id, { timeout })
}

export function previewDocuments(files) {
  const data = new FormData()
  for (const file of files) data.append('files', file)
  return adminRequest.post(path + '/preview', data, { timeout })
}

export function saveDraft(item, confirmation) {
  const data = new FormData()
  const options = {
    category: item.category.trim(),
    jobDirection: item.jobDirection,
    excluded: [...item.excluded],
    edits: item.edits,
    confirmation,
  }
  data.append('file', item.file)
  data.append('options', new Blob([JSON.stringify(options)], { type: 'application/json' }))
  return adminRequest.post(path + '/drafts', data, { timeout })
}
