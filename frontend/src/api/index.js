import request from './request'


export const authApi = {
  login: (data) => request.post('/login', data),
  register: (data) => request.post('/register', data),
  logout: () => request.post('/logout', null, { silent: true })
}

export const userApi = {
  me: () => request.get('/users/me'),
  updateMe: (data) => request.put('/users/me', data),
  /** 修改密码：成功后旧令牌立即失效，需要重新登录 */
  changePassword: (data) => request.put('/users/me/password', data)
}

export const roomApi = {
  /** 列表：page / size / status / keyword */
  list: (params) => request.get('/rooms', { params }),
  detail: (id) => request.get(`/rooms/${id}`),
  create: (data) => request.post('/rooms', data),
  update: (id, data) => request.put(`/rooms/${id}`, data),
  remove: (id) => request.delete(`/rooms/${id}`),
  /** 座位布局：rowCount / colCount / seats[] */
  seats: (id) => request.get(`/rooms/${id}/seats`),
  /** 批量生成座位：rows / cols */
  generateSeats: (id, data) => request.post(`/rooms/${id}/seats/batch`, data),
  freeSeats: (id, params) => request.get(`/rooms/${id}/free-seats`, { params, silent: true }),
  recommendedSeats: (id, params) => request.get(`/rooms/${id}/recommended-seats`, { params, silent: true })
}

export const adminApi = {
  statistics: (params) => request.get('/admin/statistics', { params }),
  updateSeat: (id, data) => request.put(`/admin/seats/${id}`, data),
  bookings: (params) => request.get('/admin/bookings', { params }),
  users: (params) => request.get('/admin/users', { params }),
  credit: (id) => request.get(`/admin/users/${id}/credit`),
  updateUserStatus: (id, status) => request.put(`/admin/users/${id}/status`, { status })
}

export const bookingApi = {
  create: (data) => request.post('/bookings', data),
  list: (params) => request.get('/bookings', { params }),
  detail: (id) => request.get(`/bookings/${id}`),
  cancel: (id, reason) => request.delete(`/bookings/${id}`, { params: { reason } })
}

export const checkInApi = {
  code: (bookingId) => request.get(`/bookings/${bookingId}/check-in-code`),
  checkIn: (bookingId, code) => request.post(`/bookings/${bookingId}/check-in`, { code }),
  checkOut: (bookingId) => request.post(`/bookings/${bookingId}/check-out`)
}

export const notificationApi = {
  list: (params) => request.get('/notifications', { params }),
  unreadCount: () => request.get('/notifications/unread-count', { silent: true }),
  markRead: (id) => request.put(`/notifications/${id}/read`, null, { silent: true }),
  markAllRead: () => request.put('/notifications/read-all')
}

export const violationApi = {
  myCredit: () => request.get('/violations/me/credit'),
  myList: (params) => request.get('/violations/me', { params }),
  /** 管理员：全部违约记录 */
  list: (params) => request.get('/violations', { params }),
  revoke: (id, reason) => request.post(`/violations/${id}/revoke`, { reason }),
  manualDeduct: (data) => request.post('/violations/manual', data)
}
