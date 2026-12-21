import adminRequest from '@/utils/adminRequest'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理端 Markdown 文档预览与草稿接口
 */
const path = '/knowledge/documents'
const timeout = 60000

export const jobs = { FRONTEND: '前端', BACKEND: '后端', COMMON: '通用' }

export function listDocuments(deleted = false) {
  return adminRequest.get(path, { params: { deleted } })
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

const tasksPath = '/knowledge/tasks'

export function submitImport(id) {
  return adminRequest.post(path + '/' + id + '/import')
}

export function setDocumentActive(id, active) {
  return adminRequest.post(path + '/' + id + (active ? '/activate' : '/deactivate'))
}

export function listImportTasks() {
  return adminRequest.get(tasksPath)
}

export function listTaskChunks(id) {
  return adminRequest.get(tasksPath + '/' + id + '/chunks')
}

export function cancelImport(id) {
  return adminRequest.post(tasksPath + '/' + id + '/cancel')
}

export function retryImport(id) {
  return adminRequest.post(tasksPath + '/' + id + '/retry')
}

export function setDocumentDeleted(id, deleted) {
  return deleted
    ? adminRequest.delete(path + '/' + id)
    : adminRequest.post(path + '/' + id + '/restore')
}

const chunksPath = '/knowledge/chunks'

export function listChunks(params) {
  return adminRequest.get(chunksPath, { params })
}

export function getChunkContent(id) {
  return adminRequest.get(chunksPath + '/' + id)
}

export function saveChunk(id, data) {
  return id
    ? adminRequest.put(chunksPath + '/' + id, data, { timeout })
    : adminRequest.post(chunksPath, data, { timeout })
}

export function searchKnowledge(data) {
  return adminRequest.post('/knowledge/search', data)
}
