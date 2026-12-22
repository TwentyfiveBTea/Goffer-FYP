import { fetchEventSource, EventStreamContentType } from '@microsoft/fetch-event-source'
import request, { baseURL } from '@/utils/request'
import { useUserStore } from '@/stores'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立硬件监测连接与用户鉴权事件流
 */
const path = '/goffer/hardware'

export async function listDevices() {
  const response = await request.get(path + '/devices')
  return response.data.data
}

export async function control(device, action, controlId, collectionId) {
  const response = await request.post(
    path + '/devices/' + encodeURIComponent(device) + '/' + action,
    { controlId, collectionId },
  )
  return response.data.data
}

export function subscribe(collection, signal, onmessage) {
  return fetchEventSource(baseURL + path + '/stream/' + collection, {
    signal,
    openWhenHidden: true,
    headers: { Authorization: 'Bearer ' + useUserStore().token },
    async onopen(response) {
      if (
        !response.ok ||
        !response.headers.get('content-type')?.startsWith(EventStreamContentType)
      ) {
        throw new Error('监测连接已失效')
      }
    },
    onmessage(event) {
      if (event.data) onmessage(JSON.parse(event.data))
    },
    onerror(error) {
      throw error
    },
  })
}
