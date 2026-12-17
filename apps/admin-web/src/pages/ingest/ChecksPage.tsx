import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  App,
  Button,
  Form,
  InputNumber,
  Modal,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useState } from 'react';
import PageHeader from '../../components/PageHeader';
import type { CheckView } from '../../services/ingestChecks';
import { listChecks, updateCheck } from '../../services/ingestChecks';
import { errorMessage } from '../../shared/format';

/** 入库校验组件：启停与参数的全局配置，库内配置覆盖 yml/properties 默认值、保存即生效。 */
export default function ChecksPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<CheckView | null>(null);
  const [form] = Form.useForm<Record<string, number>>();

  const checksQuery = useQuery({ queryKey: ['ingest-checks'], queryFn: listChecks });

  const invalidate = () => void queryClient.invalidateQueries({ queryKey: ['ingest-checks'] });

  const toggleMutation = useMutation({
    mutationFn: (vars: { key: string; enabled: boolean }) =>
      updateCheck(vars.key, { enabled: vars.enabled }),
    onSuccess: (_data, vars) => {
      message.success(vars.enabled ? '组件已启用' : '组件已停用');
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const paramsMutation = useMutation({
    mutationFn: (vars: { key: string; params: Record<string, number> }) =>
      updateCheck(vars.key, { params: vars.params }),
    onSuccess: () => {
      message.success('参数已保存');
      setEditing(null);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const openParams = (record: CheckView) => {
    const values: Record<string, number> = {};
    for (const def of record.paramDefs ?? []) {
      values[def.name!] = (record.params?.[def.name!] ?? def.defaultValue ?? 0) as number;
    }
    form.setFieldsValue(values);
    setEditing(record);
  };

  const saveParams = async () => {
    if (!editing) return;
    const values = await form.validateFields();
    paramsMutation.mutate({ key: editing.key!, params: values });
  };

  const columns: TableProps<CheckView>['columns'] = [
    {
      title: '组件名称',
      dataIndex: 'name',
      key: 'name',
      width: 220,
      render: (value: string, record) => (
        <Space size={8}>
          <Typography.Text strong>{value}</Typography.Text>
          {record.mandatory ? <Tag>不可停用</Tag> : null}
        </Space>
      ),
    },
    {
      title: '组件描述',
      dataIndex: 'description',
      key: 'description',
      render: (value: string) => <Typography.Text type="secondary">{value}</Typography.Text>,
    },
    {
      title: '组件状态',
      key: 'state',
      width: 240,
      align: 'right',
      render: (_value, record) => (
        <Space size={16}>
          {(record.paramDefs ?? []).length > 0 ? (
            <Button
              type="link"
              size="small"
              onClick={() => openParams(record)}
              style={{ paddingInline: 0 }}
            >
              参数
            </Button>
          ) : null}
          <Space size={6}>
            <Switch
              checked={record.enabled}
              size="small"
              disabled={record.mandatory}
              loading={toggleMutation.isPending && toggleMutation.variables?.key === record.key}
              onChange={(checked) => toggleMutation.mutate({ key: record.key!, enabled: checked })}
              aria-label={`${record.enabled ? '停用' : '启用'}组件 ${record.name}`}
            />
            <Typography.Text type={record.enabled ? undefined : 'secondary'} style={{ fontSize: 13 }}>
              {record.enabled ? '启用' : '停用'}
            </Typography.Text>
          </Space>
        </Space>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="checks-title">
      <PageHeader
        title="校验组件"
        titleId="checks-title"
        description="配置图片入库前的校验组件：停用的组件不参与校验；参数修改立即生效并覆盖 yml 默认值（未配置过参数的组件走默认）。"
      />

      <div className="table-card">
        <Table<CheckView>
          rowKey="key"
          size="middle"
          columns={columns}
          dataSource={checksQuery.data ?? []}
          loading={checksQuery.isPending}
          pagination={false}
          locale={{
            emptyText: checksQuery.isError
              ? `加载失败：${errorMessage(checksQuery.error)}`
              : '加载中…',
          }}
        />
      </div>

      <Modal
        title={editing ? `${editing.name} · 参数` : '参数'}
        open={editing != null}
        onCancel={() => setEditing(null)}
        onOk={() => void saveParams()}
        okText="保存"
        cancelText="取消"
        confirmLoading={paramsMutation.isPending}
        destroyOnHidden
      >
        <Form form={form} layout="vertical" style={{ marginTop: 12 }}>
          {(editing?.paramDefs ?? []).map((def) => (
            <Form.Item
              key={def.name}
              name={def.name}
              label={`${def.name}（默认 ${def.defaultValue}）`}
              rules={[
                { required: true, message: `请输入 ${def.name}` },
                ...(def.min != null ? [{ type: 'number', min: def.min as number, message: `不能小于 ${def.min}` } as const] : []),
                ...(def.max != null ? [{ type: 'number', max: def.max as number, message: `不能大于 ${def.max}` } as const] : []),
              ]}
            >
              <InputNumber style={{ width: '100%' }} precision={def.type === 'double' ? 4 : 0} />
            </Form.Item>
          ))}
        </Form>
      </Modal>
    </div>
  );
}
