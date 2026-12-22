import { App, Alert, Button, Drawer, Flex, Form, Input, Popover, Select, Switch } from 'antd';
import { QuestionCircleOutlined } from '@ant-design/icons';
import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import type { SourceType, SourceView } from '../../services/sources';
import { createSource, updateSource } from '../../services/sources';
import { errorMessage } from '../../shared/format';
import { CONFIG_FIELD_HELP, CONFIG_TEMPLATES } from './configTemplates';

interface SourceFormValues {
  name: string;
  adapterType: SourceType;
  config: string;
  enabled: boolean;
  homepageUrl?: string;
}

interface Props {
  open: boolean;
  /** null 表示新增 */
  source: SourceView | null;
  onClose: () => void;
}

const NAME_PATTERN = /^[a-z0-9][a-z0-9_-]{1,62}$/;

export default function SourceFormDrawer({ open, source, onClose }: Props) {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<SourceFormValues>();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const editing = source !== null;
  const adapterType = Form.useWatch('adapterType', form) as SourceType | undefined;
  const help = adapterType ? CONFIG_FIELD_HELP[adapterType] : undefined;

  useEffect(() => {
    if (!open) {
      return;
    }
    setSubmitError(null);
    if (source) {
      form.setFieldsValue({
        name: source.name,
        adapterType: source.adapterType as SourceType,
        config: JSON.stringify(source.config, null, 2),
        enabled: source.enabled,
        homepageUrl: source.homepageUrl ?? '',
      });
    } else {
      form.setFieldsValue({
        name: '',
        adapterType: 'api',
        config: CONFIG_TEMPLATES.api,
        enabled: true,
        homepageUrl: '',
      });
    }
  }, [open, source, form]);

  const saveMutation = useMutation({
    mutationFn: async (values: SourceFormValues) => {
      const config = JSON.parse(values.config) as Record<string, unknown>;
      const homepageUrl = (values.homepageUrl ?? '').trim();
      if (source) {
        const configUnchanged = values.config.trim() === JSON.stringify(source.config, null, 2).trim();
        if (!source.configured && configUnchanged && values.adapterType === source.adapterType) {
          // 代码/预设默认定义的运行镜像行：只更新启用状态与官网，不把空 config 落库
          return updateSource(source.id, { enabled: values.enabled, homepageUrl });
        }
        return updateSource(source.id, {
          adapterType: values.adapterType,
          config,
          enabled: values.enabled,
          homepageUrl,
        });
      }
      return createSource({
        name: values.name.trim(),
        adapterType: values.adapterType,
        config,
        enabled: values.enabled,
        homepageUrl,
      });
    },
  });

  const handleTypeChange = (next: SourceType) => {
    const current = (form.getFieldValue('config') as string | undefined) ?? '';
    const trimmed = current.trim();
    const untouched = trimmed === '' || Object.values(CONFIG_TEMPLATES).some((tpl) => tpl.trim() === trimmed);
    if (untouched) {
      form.setFieldValue('config', CONFIG_TEMPLATES[next]);
    }
  };

  const handleFinish = async (values: SourceFormValues) => {
    setSubmitError(null);
    try {
      await saveMutation.mutateAsync(values);
      message.success(editing ? '图源已更新，配置即时生效' : '图源已创建，配置即时生效');
      void queryClient.invalidateQueries({ queryKey: ['sources'] });
      onClose();
    } catch (e) {
      setSubmitError(errorMessage(e, '保存失败'));
    }
  };

  return (
    <Drawer
      open={open}
      onClose={onClose}
      title={editing ? `编辑图源 · ${source?.name}` : '新增图源'}
      size={680}
      maskClosable={false}
    >
      {submitError ? (
        <Alert type="error" showIcon title={submitError} style={{ marginBottom: 16 }} role="alert" />
      ) : null}
      <Form<SourceFormValues>
        form={form}
        layout="vertical"
        requiredMark={false}
        onFinish={handleFinish}
        disabled={saveMutation.isPending}
      >
        <Form.Item
          label="图源名称"
          name="name"
          extra="小写字母、数字、- 或 _，2–63 位；会进入存储路径与图片来源标识，创建后不可修改。"
          rules={[
            { required: true, message: '请输入图源名称' },
            { pattern: NAME_PATTERN, message: '需为小写字母、数字、- 或 _，2–63 位，且以字母或数字开头' },
          ]}
        >
          <Input placeholder="例如 cleveland-decl" autoComplete="off" disabled={editing} />
        </Form.Item>

        <Form.Item label="适配器类型" name="adapterType" rules={[{ required: true }]}>
          <Select
            onChange={handleTypeChange}
            options={[
              { value: 'api', label: 'API 接口（声明式 HTTP + JSON 解析）' },
              { value: 'site', label: '站点页面（声明式 HTML 选择器）' },
              { value: 'directory', label: '本地目录（服务器路径扫描）' },
            ]}
          />
        </Form.Item>

        <Form.Item
          label="官网地址"
          name="homepageUrl"
          extra="可选；图源管理列表会显示「访问官网」入口。"
          rules={[
            {
              validator: async (_rule, value: string | undefined) => {
                const v = (value ?? '').trim();
                if (!v) return;
                if (!/^https?:\/\//i.test(v)) {
                  throw new Error('官网地址需以 http:// 或 https:// 开头');
                }
              },
            },
          ]}
        >
          <Input placeholder="https://example.com/" autoComplete="off" allowClear />
        </Form.Item>

        <Form.Item
          name="config"
          label={
            <span className="config-label">
              配置 JSON
              <Popover
                trigger="click"
                placement="leftTop"
                title="配置属性说明"
                content={
                  help ? (
                    <div className="config-help-content">
                      <p className="config-help-intro">{help.intro}</p>
                      <dl className="config-help-list">
                        {help.fields.map((item) => (
                          <div key={item.field} className="config-help-row">
                            <dt>{item.field}</dt>
                            <dd>{item.desc}</dd>
                          </div>
                        ))}
                      </dl>
                      <p className="config-help-note">{help.note}</p>
                    </div>
                  ) : (
                    <div className="config-help-content">请先选择适配器类型</div>
                  )
                }
              >
                <Button
                  type="link"
                  size="small"
                  icon={<QuestionCircleOutlined />}
                  className="config-help-btn"
                  aria-label="配置说明"
                >
                  配置说明
                </Button>
              </Popover>
            </span>
          }
          extra='键名使用 kebab-case，与 YAML 配置同构。name 可省略，保存时自动补齐为图源名称；密钥请写 "${ENV_NAME}"，不要写明文。'
          rules={[
            { required: true, message: '请填写配置 JSON' },
            {
              validator: async (_rule, value: string | undefined) => {
                if (!value || !value.trim()) {
                  return;
                }
                let parsed: unknown;
                try {
                  parsed = JSON.parse(value);
                } catch (e) {
                  throw new Error(`JSON 解析失败：${e instanceof Error ? e.message : '格式错误'}`);
                }
                if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
                  throw new Error('配置必须是一个 JSON 对象');
                }
              },
            },
          ]}
        >
          <Input.TextArea
            className="mono code-editor"
            rows={18}
            spellCheck={false}
            placeholder="在这里粘贴或编辑 JSON 配置"
            aria-label="配置 JSON"
          />
        </Form.Item>

        <Form.Item label="启用" name="enabled" valuePropName="checked">
          <Switch aria-label="启用图源" />
        </Form.Item>

        <Flex justify="flex-end" gap={8} style={{ marginTop: 8 }}>
          <Button onClick={onClose} disabled={saveMutation.isPending}>
            取消
          </Button>
          <Button type="primary" htmlType="submit" loading={saveMutation.isPending}>
            保存
          </Button>
        </Flex>
      </Form>
    </Drawer>
  );
}
