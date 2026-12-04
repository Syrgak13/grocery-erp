import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { homePathFor, useAuth } from '@/shared/auth/useAuth'
import { Button } from '@/shared/ui/button'
import { toast } from '@/shared/ui/toast'
import { AuthCard } from './AuthCard'
import { ChangePasswordForm } from './ChangePasswordForm'

/** P01b. Обязательная смена временного пароля (FR-008): до неё другие разделы недоступны. */
export function ChangePasswordPage() {
  const { t } = useTranslation('auth')
  const { user, logout } = useAuth()
  const navigate = useNavigate()
  const temporary = user?.mustChangePassword ?? false
  return (
    <AuthCard
      title={temporary ? t('changePassword.temporaryTitle') : t('changePassword.title')}
      subtitle={temporary ? t('changePassword.temporarySubtitle') : undefined}
      footer={
        <Button variant="link" onClick={() => void logout()}>
          {t('changePassword.logout')}
        </Button>
      }
    >
      <ChangePasswordForm
        temporary={temporary}
        onDone={() => {
          toast.success(t('changePassword.done'))
          navigate(homePathFor(user?.role), { replace: true })
        }}
      />
    </AuthCard>
  )
}
