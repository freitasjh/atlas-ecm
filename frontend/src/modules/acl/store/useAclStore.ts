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

  const hasTarget = computed(() => panelOpen.value && resourceId.value !== null)

  function openPanel(input: {
    resourceType: AclResourceType
    resourceId: string
    resourceName?: string
    resourcePath?: string
    canManage?: boolean
  }): void {
    resourceType.value = input.resourceType
    resourceId.value = input.resourceId
    resourceName.value = input.resourceName ?? ''
    resourcePath.value = input.resourcePath ?? ''
    canManage.value = input.canManage ?? true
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
  }

  return { panelOpen, resourceType, resourceId, resourceName, resourcePath, canManage, hasTarget, openPanel, closePanel, setCanManage, $reset }
})
