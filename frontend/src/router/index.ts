import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import BlankLayout from '@/layouts/BlankLayout.vue'
import DefaultLayout from '@/layouts/DefaultLayout.vue'
import { createAuthGuard } from '@/router/guards'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { isTokenExpired } from '@/modules/auth/service/authService'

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
      }
    },
    () => {
      useAuthStore().logoutSilent()
    },
  ),
)

export default router
