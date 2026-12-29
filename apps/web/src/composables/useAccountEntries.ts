import { computed } from 'vue'
import { session } from '@/api/client'
import { firstAdminPath, hasPermission, showPortalEntry } from '@/api/permissions'
import type { IconName } from '@/components/icons'

interface Badge { icon: IconName; label: string }
interface Entry extends Badge { to: string; hint: string }

/** 登录、注册页共用同一份会话视图，刷新身份和退出后同步更新。 */
export function useAccountEntries() {
    const signedIn = computed(() => Boolean(session.accessToken))
    const permissions = computed(() => {
        const items: Badge[] = [{ icon: 'claim', label: '学者认领' }]
        if (showPortalEntry()) items.push({ icon: 'id-card', label: '门户维护' })
        if (hasPermission('collection:manage')) items.push({ icon: 'database', label: '采集管理' })
        if (hasPermission('claim:review')) items.push({ icon: 'locked', label: '认领审核' })
        if (hasPermission('data:govern')) items.push({ icon: 'network', label: '数据治理' })
        if (hasPermission('permission:configure')) items.push({ icon: 'locked', label: '权限配置' })
        return items
    })
    const workEntries = computed(() => {
        if (!signedIn.value) return []
        const entries: Entry[] = [
            { to: '/workbench/claims', icon: 'claim', label: '我的申请', hint: '查看认领进度' },
        ]
        const adminPath = firstAdminPath()
        if (adminPath) entries.push({ to: adminPath, icon: 'database', label: '管理工作台', hint: '打开已授权模块' })
        return entries
    })
    return { signedIn, permissions, workEntries }
}
