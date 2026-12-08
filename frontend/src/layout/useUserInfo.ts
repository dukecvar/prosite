import { useOutletContext } from 'react-router-dom'
import type { UserInfo } from '../api/client'

/** Userinfo fetched once by Shell and passed to routed pages via outlet context. */
export function useUserInfo(): UserInfo {
  return useOutletContext<UserInfo>()
}
