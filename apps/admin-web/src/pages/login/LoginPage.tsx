import {
  ApiOutlined,
  ApartmentOutlined,
  LockOutlined,
  SafetyCertificateOutlined,
  ThunderboltOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { Alert, Button, Checkbox, Form, Input } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import BrandMark from '../../components/BrandMark';
import { login, saveAccessToken } from '../../services/auth';
import { errorMessage } from '../../shared/format';

interface LoginFormValues {
  account: string;
  password: string;
  remember: boolean;
}

const REMEMBER_KEY = 'wallora_admin_account';

function readRememberedAccount(): string {
  try {
    return window.localStorage.getItem(REMEMBER_KEY) ?? '';
  } catch {
    return '';
  }
}

export default function LoginPage() {
  const navigate = useNavigate();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const rememberedAccount = readRememberedAccount();

  const handleFinish = async (values: LoginFormValues) => {
    setSubmitting(true);
    setError(null);
    try {
      const tokens = await login(values.account.trim(), values.password);
      if (tokens.role !== 'admin') {
        setError('该账号不是管理员，无法进入管理端。请使用管理员账号登录。');
        return;
      }
      saveAccessToken(tokens.accessToken);
      try {
        if (values.remember) {
          window.localStorage.setItem(REMEMBER_KEY, values.account.trim());
        } else {
          window.localStorage.removeItem(REMEMBER_KEY);
        }
      } catch {
        // 隐私模式下 localStorage 不可写，不影响登录
      }
      navigate('/', { replace: true });
    } catch (e) {
      setError(errorMessage(e, '登录失败，请检查账号和密码'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="login-page">
      <section className="login-hero" aria-label="Wallora 管理端介绍">
        <div className="login-hero-glow login-hero-glow--a" aria-hidden="true" />
        <div className="login-hero-glow login-hero-glow--b" aria-hidden="true" />
        <div className="login-hero-grid" aria-hidden="true" />
        <div className="login-hero-inner">
          <div className="login-hero-brand">
            <BrandMark size={38} tone="dark" />
            <span>Wallora</span>
          </div>

          <div className="login-hero-copy">
            <span className="login-hero-eyebrow">CONTENT OPERATIONS</span>
            <h1>内容运营后台</h1>
            <p>接入图源、调度采集、维护分类与标签，让每一张壁纸都有迹可循。</p>
          </div>

          <ul className="login-hero-points">
            <li>
              <span className="point-icon">
                <ApiOutlined />
              </span>
              <div>
                <strong>声明式图源</strong>
                <span>API 与站点配置统一维护，库内保存即时生效</span>
              </div>
            </li>
            <li>
              <span className="point-icon">
                <ThunderboltOutlined />
              </span>
              <div>
                <strong>采集与批次</strong>
                <span>手工触发或定时调度，逐条追踪入库状态</span>
              </div>
            </li>
            <li>
              <span className="point-icon">
                <ApartmentOutlined />
              </span>
              <div>
                <strong>分类与标签</strong>
                <span>两级分类树与检索关键词，助力用户发现内容</span>
              </div>
            </li>
          </ul>

          <div className="login-hero-foot">© 2026 Wallora · 内部运营系统</div>
        </div>
      </section>

      <section className="login-panel">
        <div className="login-form-wrap">
          <div className="login-mobile-brand">
            <BrandMark size={34} />
            <span>Wallora 管理端</span>
          </div>

          <div className="login-welcome">
            <h2>欢迎回来</h2>
            <p>登录管理员账号，继续管理 Wallora 的内容与采集任务。</p>
          </div>

          {error ? (
            <Alert type="error" showIcon title={error} style={{ marginTop: 20 }} role="alert" />
          ) : null}

          <Form<LoginFormValues>
            className="login-form"
            layout="vertical"
            size="large"
            requiredMark={false}
            initialValues={{ account: rememberedAccount, remember: Boolean(rememberedAccount) }}
            onFinish={handleFinish}
          >
            <Form.Item
              name="account"
              rules={[{ required: true, whitespace: true, message: '请输入邮箱或手机号' }]}
            >
              <Input
                id="login-account"
                prefix={<UserOutlined aria-hidden="true" />}
                placeholder="邮箱或手机号"
                aria-label="账号"
                autoComplete="username"
                autoFocus
              />
            </Form.Item>
            <Form.Item name="password" rules={[{ required: true, message: '请输入密码' }]}>
              <Input.Password
                id="login-password"
                prefix={<LockOutlined aria-hidden="true" />}
                placeholder="密码"
                aria-label="密码"
                autoComplete="current-password"
              />
            </Form.Item>
            <div className="login-options">
              <Form.Item name="remember" valuePropName="checked" noStyle>
                <Checkbox>记住账号</Checkbox>
              </Form.Item>
              <span className="login-options-hint">仅管理员可登录</span>
            </div>
            <Form.Item style={{ marginBottom: 0 }}>
              <Button
                type="primary"
                htmlType="submit"
                className="login-submit"
                block
                loading={submitting}
              >
                登录
              </Button>
            </Form.Item>
          </Form>

          <div className="login-notice">
            <SafetyCertificateOutlined className="login-notice-icon" aria-hidden="true" />
            {/*<span>*/}
            {/*  首次部署请通过环境变量 <code>WALLORA_ADMIN_EMAIL</code> 与{' '}*/}
            {/*  <code>WALLORA_ADMIN_PASSWORD</code> 引导创建管理员账号。*/}
            {/*</span>*/}
          </div>
        </div>
      </section>
    </main>
  );
}
