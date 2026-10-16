import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { AclResourceType } from '@/modules/acl/model/acl'

export const useAclStore = defineStore('acl', () => {
  const panelOpen = ref(false)
  const resourceType = ref<AclResourceType>('folder')
  const resourceId = ref<string | null>(null)
  const resourceName = ref('')
  const resourcePath = ref('')
  const canManage = ref(true)
  /** ADR-025: the opened node is inside the personal area — the panel opens read-only/blocked. */
  const personal = ref(false)

  const hasTarget = computed(() => panelOpen.value && resourceId.value !== null)

  function openPanel(input: {
    resourceType: AclResourceType
    resourceId: string
    resourceName?: string
    resourcePath?: string
    canManage?: boolean
    personal?: boolean
  }): void {
    resourceType.value = input.resourceType
    resourceId.value = input.resourceId
    resourceName.value = input.resourceName ?? ''
    resourcePath.value = input.resourcePath ?? ''
    canManage.value = input.canManage ?? true
    personal.value = input.personal === true
    panelOpen.value = true
  }

  function closePanel(): void {
    panelOpen.value = false
    resourceId.value = null
  }

  function setCanManage(value: boolean): void {
    canManage.value = value
  }

  function $reset(): void {
    panelOpen.value = false
    resourceType.value = 'folder'
    resourceId.value = null
    resourceName.value = ''
    resourcePath.value = ''
    canManage.value = true
    personal.value = false
  }

  return { panelOpen, resourceType, resourceId, resourceName, resourcePath, canManage, personal, hasTarget, openPanel, closePanel, setCanManage, $reset }
})
