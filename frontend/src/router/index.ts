import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import BlankLayout from '@/layouts/BlankLayout.vue'
import DefaultLayout from '@/layouts/DefaultLayout.vue'
import { createAuthGuard } from '@/router/guards'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { decodeCompanyId, isTokenExpired } from '@/modules/auth/service/authService'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    redirect: '/dashboard',
  },
  {
    path: '/login',
    name: 'login',
    meta: { publicOnly: true },
    component: () => import('@/modules/auth/pages/LoginView.vue'),
  },
  {
    path: '/register',
    component: BlankLayout,
    meta: { requiresRole: 'PLATFORM_ADMIN' },
    children: [
      {
        path: '',
        name: 'register',
        meta: { requiresRole: 'PLATFORM_ADMIN' },
        component: () => import('@/modules/auth/pages/RegisterView.vue'),
      },
    ],
  },
  {
    path: '/select-company',
    component: BlankLayout,
    children: [
      {
        path: '',
        name: 'select-company',
        component: () => import('@/modules/auth/pages/SelectCompanyView.vue'),
      },
    ],
  },
  {
    path: '/companies',
    component: DefaultLayout,
    meta: { requiresRole: 'PLATFORM_ADMIN' },
    children: [
      {
        path: '',
        name: 'companies',
        meta: { requiresRole: 'PLATFORM_ADMIN' },
        component: () => import('@/modules/company/pages/CompanyListView.vue'),
      },
      {
        path: 'new',
        name: 'company-new',
        meta: { requiresRole: 'PLATFORM_ADMIN' },
        component: () => import('@/modules/company/pages/CompanyFormView.vue'),
      },
      {
        path: ':id',
        name: 'company-edit',
        meta: { requiresRole: 'PLATFORM_ADMIN' },
        component: () => import('@/modules/company/pages/CompanyFormView.vue'),
      },
    ],
  },
  {
    path: '/users',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'users',
        meta: { requiresTenant: true },
        component: () => import('@/modules/users/pages/UserListView.vue'),
      },
    ],
  },
  {
    path: '/groups',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'groups',
        meta: { requiresTenant: true },
        component: () => import('@/modules/groups/pages/GroupListView.vue'),
      },
    ],
  },
  {
    path: '/folders',
    redirect: '/drive',
  },
  {
    path: '/folders/:id',
    redirect: (to) => `/drive/${String(to.params.id)}`,
  },
  {
    path: '/drive',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'drive',
        meta: { requiresTenant: true },
        component: () => import('@/modules/drive/pages/BrowseView.vue'),
      },
      {
        path: ':id',
        name: 'drive-detail',
        meta: { requiresTenant: true },
        props: true,
        component: () => import('@/modules/drive/pages/BrowseView.vue'),
      },
    ],
  },
  {
    path: '/documents',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'documents',
        meta: { requiresTenant: true },
        redirect: '/drive',
      },
      {
        path: ':id',
        name: 'document-detail',
        meta: { requiresTenant: true },
        props: true,
        component: () => import('@/modules/documents/pages/DocumentDetailView.vue'),
      },
    ],
  },
  {
    path: '/types',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'types',
        meta: { requiresTenant: true },
        component: () => import('@/modules/types/pages/TypesListView.vue'),
      },
    ],
  },
  {
    path: '/dashboard',
    component: DefaultLayout,
    meta: { requiresTenant: true },
    children: [
      {
        path: '',
        name: 'dashboard',
        meta: { requiresTenant: true },
        component: () => import('@/modules/auth/pages/DashboardShell.vue'),
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/modules/auth/pages/NotFoundView.vue'),
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(
  createAuthGuard(
    () => {
      const auth = useAuthStore()
      const token = auth.accessToken ?? localStorage.getItem('accessToken')
      if (token && isTokenExpired(token)) return { isAuthenticated: false, needsCompany: false, expired: true, hasToken: false, isPlatformAdmin: false }
      return {
        isAuthenticated: auth.isAuthenticated,
        needsCompany: auth.needsCompanySelection,
        hasToken: token !== null,
        isPlatformAdmin: auth.isPlatformAdmin,
        hasCompanyContext: token !== null ? decodeCompanyId(token) !== null : false,
      }
    },
    () => {
      useAuthStore().logoutSilent()
    },
  ),
)

export default router
