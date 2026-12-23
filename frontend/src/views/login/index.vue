<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { Key, Loading, Lock, User } from '@element-plus/icons-vue'
import { captchaApi } from '../../api/auth'
import { ApiError } from '../../api/http'
import { t, useI18n } from '../../i18n'
import { findFirstRoutePath } from '../../router/menuRoutes'
import { useAuthStore } from '../../stores/auth'
import { notifySuccess } from '../../utils/notify'
import { safeRedirect } from '../../utils/redirect'

defineOptions({ name: 'LoginView' })

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const { locale, setLocale } = useI18n()

const formRef = ref<FormInstance>()
const form = reactive({
  tenantCode: 'default',
  username: '',
  password: '',
  captcha: '',
})
const showTenant = ref(false)
const captchaLoading = ref(false)
const submitting = ref(false)
const errorMessage = ref('')
const captcha = reactive({ uuid: '', imageBase64: '' })

const expired = computed(() => route.query.reason === 'expired')
const tenantLabel = computed(() => {
  const code = form.tenantCode.trim()
  return !code || code === 'default' ? t('login.tenantDefault') : code
})
const captchaImage = computed(() =>
  captcha.imageBase64 ? `data:image/png;base64,${captcha.imageBase64}` : '',
)

// Constraint messages mirror the backend Bean Validation messages exactly
// (AuthDtos.LoginRequest): required username/password/code, username <= 64,
// password <= 128, tenantCode <= 64. The frontend never replaces server validation.
const rules = computed<FormRules>(() => ({
  tenantCode: [{ max: 64, message: t('login.validation.tenantMax'), trigger: 'blur' }],
  username: [
    {
      required: true,
      whitespace: true,
      message: t('login.validation.usernameRequired'),
      trigger: 'blur',
    },
    { max: 64, message: t('login.validation.usernameMax'), trigger: 'blur' },
  ],
  password: [
    {
      required: true,
      whitespace: true,
      message: t('login.validation.passwordRequired'),
      trigger: 'blur',
    },
    { max: 128, message: t('login.validation.passwordMax'), trigger: 'blur' },
  ],
  captcha: [
    {
      required: true,
      whitespace: true,
      message: t('login.validation.codeRequired'),
      trigger: 'blur',
    },
  ],
}))

function toggleTenant(): void {
  showTenant.value = !showTenant.value
}

async function loadCaptcha(): Promise<void> {
  if (captchaLoading.value) return
  captchaLoading.value = true
  try {
    const response = await captchaApi()
    captcha.uuid = response.uuid
    captcha.imageBase64 = response.imageBase64
  } catch {
    // The request layer already showed the backend/network message.
    captcha.uuid = ''
    captcha.imageBase64 = ''
  } finally {
    captchaLoading.value = false
  }
}

function toggleLocale(): void {
  setLocale(locale.value === 'zh-CN' ? 'en-US' : 'zh-CN')
}

async function onSubmit(): Promise<void> {
  if (submitting.value || !formRef.value) return
  errorMessage.value = ''
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (!captcha.uuid) {
    errorMessage.value = t('login.captchaRequired')
    await loadCaptcha()
    return
  }
  submitting.value = true
  try {
    await auth.login(form.tenantCode, form.username, form.password, captcha.uuid, form.captcha)
    notifySuccess(t('login.success'))
    const redirect = safeRedirect(route.query.redirect)
    const target = redirect ?? findFirstRoutePath(auth.menus) ?? '/403'
    await router.replace(target)
  } catch (error) {
    errorMessage.value =
      error instanceof ApiError
        ? error.message
        : error instanceof Error
          ? error.message
          : t('login.failed')
    form.captcha = ''
    await loadCaptcha()
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void loadCaptcha()
})
</script>

<template>
  <div class="login-page">
    <button type="button" class="locale-switch" @click="toggleLocale">
      {{ locale === 'zh-CN' ? 'English' : '简体中文' }}
    </button>

    <section class="login-brand" aria-hidden="true">
      <div class="brand-lockup">
        <span class="brand-mark">E</span>
        <div class="brand-names">
          <strong>{{ t('app.name') }}</strong>
          <span>{{ t('app.tagline') }}</span>
        </div>
      </div>

      <div class="brand-copy">
        <el-tag effect="dark" round class="brand-badge">{{ t('login.stageBadge') }}</el-tag>
        <h2>{{ t('login.brandTitle') }}</h2>
        <p>{{ t('login.brandLead') }}</p>
      </div>

      <ul class="brand-points">
        <li>{{ t('login.brandPoint1') }}</li>
        <li>{{ t('login.brandPoint2') }}</li>
        <li>{{ t('login.brandPoint3') }}</li>
      </ul>
    </section>

    <section class="login-panel">
      <el-card class="login-card" shadow="never">
        <header class="login-heading">
          <h1>{{ t('login.title') }}</h1>
          <p>{{ t('login.subtitle') }}</p>
        </header>

        <el-alert
          v-if="expired"
          class="login-alert"
          type="warning"
          show-icon
          :closable="false"
          :title="t('login.expired')"
        />
        <el-alert
          v-if="errorMessage"
          class="login-alert"
          type="error"
          show-icon
          :closable="false"
          :title="errorMessage"
          data-testid="login-error"
        />

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          class="login-form"
          @submit.prevent="onSubmit"
        >
          <el-form-item prop="tenantCode" :label="t('login.tenant')">
            <div class="tenant-field">
              <span v-if="!showTenant" class="tenant-static" data-testid="tenant-static">
                {{ tenantLabel }}
              </span>
              <el-input
                v-else
                v-model="form.tenantCode"
                :placeholder="t('login.tenantPlaceholder')"
                maxlength="64"
                clearable
                data-testid="tenant-input"
              />
              <el-button
                link
                type="primary"
                class="tenant-toggle"
                :aria-expanded="showTenant"
                @click="toggleTenant"
              >
                {{ showTenant ? t('common.cancel') : t('login.tenantToggle') }}
              </el-button>
            </div>
          </el-form-item>

          <el-form-item prop="username" :label="t('login.username')">
            <el-input
              v-model="form.username"
              :placeholder="t('login.usernamePlaceholder')"
              maxlength="64"
              autocomplete="username"
              :prefix-icon="User"
              data-testid="username"
            />
          </el-form-item>

          <el-form-item prop="password" :label="t('login.password')">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              :placeholder="t('login.passwordPlaceholder')"
              maxlength="128"
              autocomplete="current-password"
              :prefix-icon="Lock"
              data-testid="password"
            />
          </el-form-item>

          <el-form-item prop="captcha" :label="t('login.captcha')">
            <div class="captcha-row">
              <el-input
                v-model="form.captcha"
                :placeholder="t('login.captchaPlaceholder')"
                autocomplete="off"
                :prefix-icon="Key"
                data-testid="captcha-code"
              />
              <button
                type="button"
                class="captcha-trigger"
                :aria-label="t('login.captchaAlt')"
                :disabled="captchaLoading"
                data-testid="captcha-trigger"
                @click="loadCaptcha"
              >
                <img v-if="captchaImage" :src="captchaImage" :alt="t('login.captchaAlt')" />
                <span v-else class="captcha-placeholder">
                  {{ captchaLoading ? t('login.captchaLoading') : t('login.captchaFailed') }}
                </span>
                <span v-if="captchaLoading && captchaImage" class="captcha-mask">
                  <el-icon class="is-loading"><Loading /></el-icon>
                </span>
              </button>
            </div>
            <button type="button" class="captcha-refresh" @click="loadCaptcha">
              {{ t('login.captchaRefresh') }}
            </button>
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            native-type="submit"
            class="login-submit"
            :loading="submitting"
            data-testid="login-submit"
          >
            {{ submitting ? t('login.submitting') : t('login.submit') }}
          </el-button>
        </el-form>

        <footer class="login-foot">
          <span>Enterprise Platform</span>
          <span>{{ t('login.stageBadge') }}</span>
        </footer>
      </el-card>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(380px, 0.95fr);
  min-height: 100vh;
  background: var(--app-bg, #f5f7fb);
}

.locale-switch {
  position: absolute;
  top: 22px;
  right: 28px;
  z-index: 2;
  padding: 6px 14px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 999px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  background: var(--app-card, #fff);
  cursor: pointer;
}

.login-brand {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 40px;
  padding: 48px clamp(32px, 6vw, 88px);
  overflow: hidden;
  color: #fff;
  background:
    radial-gradient(circle at 85% 15%, rgba(96, 165, 250, 0.35), transparent 28rem),
    radial-gradient(circle at 10% 90%, rgba(14, 165, 233, 0.25), transparent 24rem),
    linear-gradient(145deg, #0f172a 0%, #1e3a8a 60%, #1d4ed8 100%);
}

.login-brand::after {
  position: absolute;
  right: -120px;
  bottom: -140px;
  width: 420px;
  height: 420px;
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 50%;
  content: '';
}

.brand-lockup {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  color: #1e3a8a;
  font-size: 19px;
  font-weight: 750;
  background: #fff;
}

.brand-names {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.brand-names strong {
  font-size: 16px;
  letter-spacing: 0.01em;
}

.brand-names span {
  color: rgba(255, 255, 255, 0.68);
  font-size: 12px;
}

.brand-copy {
  position: relative;
  z-index: 1;
  max-width: 560px;
}

.brand-badge {
  border-color: rgba(255, 255, 255, 0.25);
  background: rgba(255, 255, 255, 0.12);
}

.brand-copy h2 {
  margin: 22px 0 16px;
  font-size: clamp(30px, 3.6vw, 46px);
  line-height: 1.2;
  letter-spacing: -0.02em;
}

.brand-copy p {
  margin: 0;
  color: rgba(255, 255, 255, 0.78);
  font-size: 15px;
  line-height: 1.7;
}

.brand-points {
  position: relative;
  z-index: 1;
  display: grid;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
  color: rgba(255, 255, 255, 0.85);
  font-size: 13px;
}

.brand-points li {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-points li::before {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #93c5fd;
  content: '';
}

.login-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 64px 28px 40px;
}

.login-card {
  width: 100%;
  max-width: 430px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 20px;
  background: var(--app-card, #fff);
}

.login-card :deep(.el-card__body) {
  padding: 30px 30px 22px;
}

.login-heading h1 {
  margin: 0 0 6px;
  color: var(--app-text, #0f172a);
  font-size: 26px;
  letter-spacing: -0.02em;
}

.login-heading p {
  margin: 0 0 20px;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}

.login-alert {
  margin-bottom: 16px;
}

.tenant-field {
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  width: 100%;
  min-height: 40px;
}

.tenant-static {
  color: var(--app-text, #0f172a);
  font-size: 14px;
}

.tenant-toggle {
  flex-shrink: 0;
  font-size: 12px;
}

.captcha-row {
  display: flex;
  align-items: stretch;
  gap: 10px;
  width: 100%;
}

.captcha-row :deep(.el-input) {
  flex: 1;
}

.captcha-trigger {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 130px;
  height: 40px;
  padding: 0;
  overflow: hidden;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 8px;
  background: #f8fafc;
  cursor: pointer;
}

.captcha-trigger img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.captcha-placeholder {
  padding: 0 8px;
  color: #64748b;
  font-size: 11px;
  line-height: 1.4;
}

.captcha-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #1d4ed8;
  font-size: 18px;
  background: rgba(255, 255, 255, 0.72);
}

.captcha-refresh {
  margin-top: 4px;
  padding: 0;
  border: 0;
  color: var(--el-color-primary);
  font-size: 12px;
  background: none;
  cursor: pointer;
}

.login-submit {
  width: 100%;
  margin-top: 8px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.login-foot {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-top: 22px;
  padding-top: 14px;
  border-top: 1px solid var(--app-border, #e2e8f0);
  color: var(--app-text-muted, #94a3b8);
  font-size: 11px;
}

@media (max-width: 960px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .login-brand {
    display: none;
  }

  .login-panel {
    padding: 72px 18px 32px;
  }
}
</style>
