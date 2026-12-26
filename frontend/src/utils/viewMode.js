/** 用户手选的视图优先于屏幕宽度判断。 */

const VIEW_MODE_KEY = 'study-space-view-mode'

export function getViewMode() {
  return localStorage.getItem(VIEW_MODE_KEY) || ''
}

export function setViewMode(mode) {
  if (mode) {
    localStorage.setItem(VIEW_MODE_KEY, mode)
  } else {
    localStorage.removeItem(VIEW_MODE_KEY)
  }
}

/** 恢复自动判断（按屏幕宽度） */
export function clearViewMode() {
  localStorage.removeItem(VIEW_MODE_KEY)
}

export function isMobileViewport() {
  return window.matchMedia('(max-width: 820px)').matches
}
