import {
  ApiOutlined,
  CloudServerOutlined,
  CloudUploadOutlined,
  DatabaseOutlined,
  ReloadOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Badge,
  Button,
  Card,
  Checkbox,
  Col,
  Form,
  Input,
  Row,
  Segmented,
  Space,
  Switch,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import {
  formatBytes,
  getStorageInventory,
  probeStorage,
  saveStorageConfig,
  switchStorageProvider,
  syncStorage,
  type StorageProbeResult,
  type StorageSyncResult,
} from '../../services/storage';
import { errorMessage } from '../../shared/format';

const MIGRATION_STEPS = [
  {
    title: '填写并保存对象存储配置',
    detail:
      '在右侧「对象存储配置」选择快速模板（R2 / 阿里云 OSS / 腾讯云 COS / MinIO）或直接填写 Endpoint / Region / Bucket / Access Key / Secret Key 并保存；留空的密钥保持不变，配置即时生效无需重启。',
  },
  {
    title: '探测目标桶',
    detail: '点击「探测连接」，确认端点、密钥与桶可访问；切换对象存储前也会自动探测。',
  },
  {
    title: '同步本地图片与原始留档',
    detail: '点击「同步本地到对象存储」，按原 key 结构上传 images/ 与 raw/；已存在且大小一致自动跳过，可反复执行。',
  },
  {
    title: '切换存储模式',
    detail: '在左侧「当前存储 → 存储模式」切到对象存储（无需重启）：新返回的图片与下载地址立即改为预签名直连。',
  },
];

interface S3ConfigFormValues {
  endpoint: string;
  region: string;
  bucket: string;
  accessKey: string;
  secretKey: string;
  pathStyle: boolean;
}

/** S3 兼容服务模板：只填充连接参数（Endpoint / Region / Path-style），Bucket 与密钥需按实际填写。 */
const STORAGE_PRESETS: Array<{ key: string; label: string; values: Partial<S3ConfigFormValues> }> = [
  {
    key: 'r2',
    label: 'Cloudflare R2',
    values: {
      endpoint: 'https://<account-id>.r2.cloudflarestorage.com',
      region: 'auto',
      pathStyle: true,
    },
  },
  {
    key: 'oss',
    label: '阿里云 OSS',
    values: {
      endpoint: 'https://oss-cn-hangzhou.aliyuncs.com',
      region: 'oss-cn-hangzhou',
      pathStyle: true,
    },
  },
  {
    key: 'cos',
    label: '腾讯云 COS',
    values: {
      endpoint: 'https://cos.ap-guangzhou.myqcloud.com',
      region: 'ap-guangzhou',
      pathStyle: true,
    },
  },
  {
    key: 'minio',
    label: 'MinIO（自建）',
    values: {
      endpoint: 'http://localhost:9000',
      region: 'us-east-1',
      pathStyle: true,
    },
  },
];

export default function StoragePage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<S3ConfigFormValues>();
  const [overwrite, setOverwrite] = useState(false);
  const [probeResult, setProbeResult] = useState<StorageProbeResult | null>(null);
  const [syncResult, setSyncResult] = useState<StorageSyncResult | null>(null);

  const inventoryQuery = useQuery({ queryKey: ['admin-storage'], queryFn: getStorageInventory });
  const inventory = inventoryQuery.data;
  const s3 = inventory?.s3;
  const provider = inventory?.provider ?? 'local';

  useEffect(() => {
    if (!s3) return;
    form.setFieldsValue({
      endpoint: s3.endpoint ?? '',
      region: s3.region || 'auto',
      bucket: s3.bucket ?? '',
      accessKey: '',
      secretKey: '',
      pathStyle: s3.pathStyle,
    });
  }, [form, s3?.endpoint, s3?.region, s3?.bucket, s3?.pathStyle, s3?.configured]);

  const probeMutation = useMutation({
    mutationFn: probeStorage,
    onSuccess: (result) => {
      setProbeResult(result);
      if (result.reachable) {
        message.success(result.message);
      } else {
        message.warning(result.message);
      }
    },
    onError: (error) => message.error(errorMessage(error, '探测失败')),
  });

  const saveConfigMutation = useMutation({
    mutationFn: (values: S3ConfigFormValues) =>
      saveStorageConfig({
        endpoint: values.endpoint?.trim() || undefined,
        region: values.region?.trim() || undefined,
        bucket: values.bucket.trim(),
        accessKey: values.accessKey?.trim() || undefined,
        secretKey: values.secretKey?.trim() || undefined,
        pathStyle: values.pathStyle,
      }),
    onSuccess: () => {
      message.success('对象存储配置已保存并生效');
      setProbeResult(null);
      void queryClient.invalidateQueries({ queryKey: ['admin-storage'] });
    },
    onError: (error) => message.error(errorMessage(error, '保存对象存储配置失败')),
  });

  const syncMutation = useMutation({
    mutationFn: () => syncStorage(overwrite),
    onSuccess: (result) => {
      setSyncResult(result);
      message.success(`同步完成：上传 ${result.uploaded}，跳过 ${result.skipped}，失败 ${result.failed}`);
      void queryClient.invalidateQueries({ queryKey: ['admin-storage'] });
    },
    onError: (error) => message.error(errorMessage(error, '同步失败')),
  });

  const switchMutation = useMutation({
    mutationFn: (next: 'local' | 's3') => switchStorageProvider(next),
    onSuccess: (next) => {
      message.success(next.provider === 's3' ? '已切换为对象存储（S3/OSS 兼容），立即生效' : '已切换为本地磁盘存储，立即生效');
      void queryClient.invalidateQueries({ queryKey: ['admin-storage'] });
    },
    onError: (error) => message.error(errorMessage(error, '切换存储模式失败')),
  });

  const confirmSync = () => {
    modal.confirm({
      title: '把本地对象同步到对象存储目标桶？',
      content: overwrite
        ? '将强制重传全部本地对象（覆盖目标桶同名对象）。'
        : '只上传目标桶中不存在或大小不一致的对象，已存在且大小一致自动跳过。',
      okText: '开始同步',
      cancelText: '取消',
      onOk: () => syncMutation.mutateAsync(),
    });
  };

  const confirmSwitch = (next: 'local' | 's3') => {
    if (next === provider || switchMutation.isPending) return;
    if (next === 's3' && !s3?.configured) {
      message.warning('请先填写并保存对象存储配置，再切换到对象存储');
      return;
    }
    modal.confirm({
      title: next === 's3' ? '切换为对象存储（S3/OSS 兼容）？' : '切换为本地磁盘存储？',
      content:
        next === 's3'
          ? '切换前会自动探测目标桶连通性，不可达则拒绝切换；成功后新返回的图片与下载地址立即改为预签名直连，无需重启。旧 /files 链接将失效，请先确保同步已完成。'
          : '切换后新返回的图片与下载地址立即改为本地 /files 签名地址，无需重启。请确保本地磁盘仍保留对象文件。',
      okText: next === 's3' ? '探测并切换' : '切换',
      cancelText: '取消',
      onOk: () => switchMutation.mutateAsync(next),
    });
  };

  return (
    <div className="admin-page admin-page--scroll" aria-labelledby="storage-title">
      <PageHeader
        title="存储管理"
        titleId="storage-title"
        description="支持在线编辑对象存储配置（S3 兼容协议：Cloudflare R2 / 阿里云 OSS / 腾讯云 COS / MinIO 等），并可在「本地磁盘 / 对象存储」之间运行时切换（即时生效、无需重启）。图片与下载地址始终由当前生效提供方实时签发，数据库只存对象 key。"
        extra={
          <Button
            icon={<ReloadOutlined />}
            onClick={() => void inventoryQuery.refetch()}
            loading={inventoryQuery.isFetching && !inventoryQuery.isPending}
          >
            刷新
          </Button>
        }
      />

      {inventoryQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="存储概览加载失败"
          description={errorMessage(inventoryQuery.error)}
          style={{ marginBottom: 16 }}
          role="alert"
        />
      ) : null}

      <Row gutter={[16, 16]} align="top">
        <Col xs={24} xl={10}>
          <Card
            className="dash-card storage-card"
            title={
              <span className="storage-card-title">
                <CloudServerOutlined /> 当前存储
              </span>
            }
            extra={
              <Tag color={provider === 's3' ? 'blue' : 'default'} variant="filled">
                provider = {provider}
              </Tag>
            }
          >
            <div className="storage-provider-hero">
              <div className="storage-provider-badge">
                {provider === 's3' ? <CloudServerOutlined /> : <DatabaseOutlined />}
              </div>
              <div>
                <div className="storage-provider-name">
                  {provider === 's3' ? '对象存储（S3 / OSS 兼容协议 · 预签名直连）' : '本地磁盘（/files 签名下发）'}
                </div>
                <Typography.Text type="secondary" className="mono storage-root" title={inventory?.localRoot}>
                  {inventory?.localRoot ?? '—'}
                </Typography.Text>
              </div>
            </div>

            <div className="storage-mode-row">
              <div>
                <div className="storage-mode-label">存储模式</div>
                <div className="storage-mode-hint">切换立即生效，无需重启服务</div>
              </div>
              <Segmented
                value={provider}
                disabled={switchMutation.isPending}
                aria-label="切换存储模式"
                onChange={(value) => confirmSwitch(value as 'local' | 's3')}
                options={[
                  { label: '本地磁盘', value: 'local' },
                  { label: '对象存储（S3/OSS）', value: 's3' },
                ]}
              />
            </div>

            <div className="storage-stats">
              <div className="storage-stat">
                <span className="storage-stat-label">本地对象总计</span>
                <span className="storage-stat-value">{inventory?.localObjects ?? 0}</span>
                <span className="storage-stat-sub">{formatBytes(inventory?.localBytes)}</span>
              </div>
              <div className="storage-stat">
                <span className="storage-stat-label">images/ 原图</span>
                <span className="storage-stat-value">{inventory?.imageObjects ?? 0}</span>
                <span className="storage-stat-sub">{formatBytes(inventory?.imageBytes)}</span>
              </div>
              <div className="storage-stat">
                <span className="storage-stat-label">raw/ 留档</span>
                <span className="storage-stat-value">{inventory?.rawObjects ?? 0}</span>
                <span className="storage-stat-sub">{formatBytes(inventory?.rawBytes)}</span>
              </div>
            </div>
            <Typography.Paragraph type="secondary" style={{ marginBottom: 0, fontSize: 12.5 }}>
              当前生效的提供方决定所有图片地址与下载地址：{provider === 's3'
                ? '列表 / 详情返回 S3 预签名地址（含 response-content-disposition 下载）。'
                : '列表 / 详情返回 /files/**?exp=&sig= 本地签名地址，下载附带 download=1。'}
            </Typography.Paragraph>
          </Card>
        </Col>

        <Col xs={24} xl={14}>
          <Card
            className="dash-card storage-card"
            title={
              <span className="storage-card-title">
                <CloudUploadOutlined /> 对象存储配置（S3 / OSS 兼容）
              </span>
            }
            extra={
              <Badge
                status={s3?.configured ? 'success' : 'default'}
                text={s3?.configured ? `已配置 · ${s3.bucket}` : '未配置'}
              />
            }
          >
            <Alert
              type="info"
              showIcon
              style={{ marginBottom: 14 }}
              title="在线配置（推荐）或环境变量兜底"
              description={
                <div className="storage-env-help">
                  <div>
                    保存后立即生效；留空的 Access Key / Secret Key 会保持已有值不变（密钥不回显）。也可用环境变量
                    <code> WALLORA_S3_ENDPOINT / REGION / BUCKET / ACCESS_KEY / SECRET_KEY </code> 作为默认值。
                  </div>
                  <div className="storage-env-tip">
                    统一通过 S3 兼容协议接入：Cloudflare R2（10GB 存储 + 出站免费，region 填 <code>auto</code>）、
                    阿里云 OSS（<code>https://oss-cn-hangzhou.aliyuncs.com</code>）、腾讯云 COS、自建 MinIO
                    均可使用，填写各自 S3 兼容 Endpoint 即可；下方提供快捷模板。
                  </div>
                </div>
              }
            />

            <div className="storage-presets">
              <span className="storage-presets-label">快速模板</span>
              <Space size={6} wrap>
                {STORAGE_PRESETS.map((preset) => (
                  <Button
                    key={preset.key}
                    size="small"
                    onClick={() => {
                      form.setFieldsValue(preset.values);
                      message.info(`已填入 ${preset.label} 的连接参数，请继续填写 Bucket 与密钥`);
                    }}
                  >
                    {preset.label}
                  </Button>
                ))}
              </Space>
            </div>

            <Form<S3ConfigFormValues>
              form={form}
              layout="vertical"
              requiredMark={false}
              initialValues={{ region: 'auto', pathStyle: true }}
              onFinish={(values) => saveConfigMutation.mutate(values)}
            >
              <Row gutter={12}>
                <Col xs={24} md={14}>
                  <Form.Item
                    name="endpoint"
                    label="Endpoint"
                    rules={[{ max: 512, message: '最多 512 个字符' }]}
                    tooltip="填写各服务商的 S3 兼容 Endpoint（含 https://）：R2 / 阿里云 OSS / 腾讯云 COS / MinIO；AWS S3 可留空使用默认端点"
                  >
                    <Input placeholder="https://oss-cn-hangzhou.aliyuncs.com 或 R2 / MinIO 地址" />
                  </Form.Item>
                </Col>
                <Col xs={12} md={5}>
                  <Form.Item name="region" label="Region" rules={[{ max: 64, message: '最多 64 个字符' }]}>
                    <Input placeholder="auto" />
                  </Form.Item>
                </Col>
                <Col xs={12} md={5}>
                  <Form.Item name="pathStyle" label="Path-style" valuePropName="checked">
                    <Switch />
                  </Form.Item>
                </Col>
              </Row>
              <Row gutter={12}>
                <Col xs={24} md={12}>
                  <Form.Item
                    name="bucket"
                    label="Bucket"
                    rules={[{ required: true, message: '请输入 Bucket' }, { max: 128, message: '最多 128 个字符' }]}
                  >
                    <Input placeholder="wallora" autoComplete="off" />
                  </Form.Item>
                </Col>
                <Col xs={24} md={12}>
                  <Form.Item name="accessKey" label="Access Key" rules={[{ max: 128, message: '最多 128 个字符' }]}>
                    <Input
                      placeholder={s3?.accessKeyConfigured ? `已配置（${s3.accessKeyHint || '****'}），留空保持不变` : 'Access Key ID'}
                      autoComplete="off"
                    />
                  </Form.Item>
                </Col>
              </Row>
              <Form.Item name="secretKey" label="Secret Key" rules={[{ max: 512, message: '最多 512 个字符' }]}>
                <Input.Password
                  placeholder={s3?.secretKeyConfigured ? '已配置，留空保持不变' : 'Secret Access Key'}
                  autoComplete="new-password"
                />
              </Form.Item>
              <Space wrap>
                <Button
                  type="primary"
                  htmlType="submit"
                  loading={saveConfigMutation.isPending}
                >
                  保存对象存储配置
                </Button>
                <Button
                  icon={<ApiOutlined />}
                  loading={probeMutation.isPending}
                  disabled={!s3?.configured}
                  onClick={() => probeMutation.mutate()}
                >
                  探测连接
                </Button>
                <Button
                  icon={<SyncOutlined />}
                  loading={syncMutation.isPending}
                  disabled={!s3?.configured}
                  onClick={confirmSync}
                >
                  同步本地到对象存储
                </Button>
                <Checkbox checked={overwrite} onChange={(event) => setOverwrite(event.target.checked)}>
                  强制重传
                </Checkbox>
              </Space>
            </Form>

            {probeResult ? (
              <Alert
                style={{ marginTop: 12 }}
                type={probeResult.reachable ? 'success' : 'warning'}
                showIcon
                title={probeResult.reachable ? '对象存储连接正常' : '对象存储连接不可用'}
                description={
                  probeResult.reachable
                    ? `${probeResult.message}，桶内当前约 ${probeResult.objects} 个对象`
                    : probeResult.message
                }
              />
            ) : null}
            {syncResult ? (
              <div className="storage-sync-result">
                <Alert
                  type={syncResult.failed > 0 ? 'warning' : 'success'}
                  showIcon
                  title={syncResult.failed > 0 ? '同步完成，但有条目失败' : '同步完成'}
                  description={`扫描 ${syncResult.scanned} · 上传 ${syncResult.uploaded}（${formatBytes(syncResult.bytesUploaded)}） · 跳过 ${syncResult.skipped} · 失败 ${syncResult.failed} · 耗时 ${(syncResult.elapsedMs / 1000).toFixed(1)}s`}
                />
                {syncResult.failures.length > 0 ? (
                  <pre className="storage-failures">{syncResult.failures.join('\n')}</pre>
                ) : null}
                {provider !== 's3' ? (
                  <Alert
                    type="info"
                    showIcon
                    title="下一步：切换存储模式"
                    description="确认全部上传成功后，在左侧「存储模式」切到对象存储即时生效；本地文件建议确认无误后再清理。"
                  />
                ) : null}
              </div>
            ) : null}
          </Card>
        </Col>
      </Row>

      <Card className="dash-card storage-steps" title="迁移与切换步骤">
        <ol className="storage-step-list">
          {MIGRATION_STEPS.map((step, index) => (
            <li key={step.title}>
              <span className="storage-step-index">{index + 1}</span>
              <div>
                <strong>{step.title}</strong>
                <p>{step.detail}</p>
              </div>
            </li>
          ))}
        </ol>
        {provider === 'local' ? null : (
          <Alert
            type="warning"
            showIcon
            title="当前已运行在 s3 提供方"
            description="本地旧 /files/** 链接不再可用；新请求返回的地址均为预签名直连。可随时在「存储模式」切回 local（无需重启），切回后 /files 链接恢复。"
          />
        )}
      </Card>
    </div>
  );
}
