// 封装格式化日期函数：YYYY.MM.DD HH:mm（含时分）
import { dayjs } from 'element-plus'

export const formatTime = (time) => {
  if (time == null || time === '') return ''
  const d = dayjs(time)
  return d.isValid() ? d.format('YYYY.MM.DD HH:mm') : ''
}
