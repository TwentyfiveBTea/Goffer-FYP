import request from '@/utils/request'

//获取邮箱验证码接口（发往指定邮箱，修改邮箱时需传新邮箱）
export const getCode = ({ email, token }) =>
  request.get('/goffer/user/send-code', {
    params: { email },
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })

//用户身份验证接口

export const authenticateUser = ({ email, emailCode }) =>
  request
    .post(
      '/goffer/user/authenticate',
      { email, emailCode },
      {
        headers: {
          'Content-Type': 'application/json',
        },
      },
    )
    .then((res) => res.data)

export const currentUsername = () => request.get('/goffer/user/username')

//修改用户名接口
export const updateUsername = ({ username }) =>
  request.put('/goffer/user/username', null, { params: { username } })

//修改邮箱接口
export const updateEmail = ({ email, emailCode }) =>
  request.put(
    '/goffer/user/email',
    { email, emailCode },
    {
      headers: {
        'Content-Type': 'application/json',
      },
    },
  )

//上传头像接口
export const updateAvatar = (avatar) => {
  const formData = new FormData()
  if (avatar) {
    formData.append('avatar', avatar)
  }
  return request.post('/goffer/user/avatar', formData)
}

//退出登录接口
export const exitLogin = () => request.post('/goffer/user/logout', {})
