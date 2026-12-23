import { CheckOutlined, CloseOutlined, EyeOutlined, ReloadOutlined, StopOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { App, Button, Form, Input, Modal, Select, Space, Table, Tag, Typography } from 'antd';
import { useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { listCategories } from '../../services/categories';
import {
  approveSubmission,
  fetchSubmissions,
  rejectSubmission,
  takedownSubmission,
  type SubmissionView,
} from '../../services/submissions';
import { errorMessage, formatDateTime } from '../../shared/format';

const STATUS_META: Record<string, { label: string; color: string }> = {
  PENDING: { label: '待审核', color: 'gold' },
  APPROVED: { label: '已通过', color: 'green' },
  REJECTED: { label: '已驳回', color: 'red' },
  REVOKED: { label: '已撤回/下架', color: 'default' },
};

/** 用户投稿审核队列：先审后发，支持预览、修正分类与标题、通过/驳回/下架。 */
export default function SubmissionsPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<string>('PENDING');
  const [preview, setPreview] = useState<SubmissionView | null>(null);
  const [approveTarget, setApproveTarget] = useState<SubmissionView | null>(null);
  const [reasonTarget, setReasonTarget] = useState<{ item: SubmissionView; action: 'reject' | 'takedown' } | null>(null);
  const [reason, setReason] = useState('');
  const [approveForm] = Form.useForm<{ title: string; categoryId?: number }>();

  const listQuery = useQuery({ queryKey: ['admin-submissions', status], queryFn: () => fetchSubmissions(status) });
  const categoriesQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });
  const submissions = listQuery.data ?? [];
  const leafCategories = (categoriesQuery.data ?? []).filter((c) => c.parentId != null);

  const invalidate = () => void queryClient.invalidateQueries({ queryKey: ['admin-submissions'] });

  const approveMutation = useMutation({
    mutationFn: ({ id, body }: { id: number; body: { title?: string; categoryId?: number | null } }) =>
      approveSubmission(id, body),
    onSuccess: (result) => {
      message.success(`投稿已通过，生成图片 #${result.imageId}`);
      setApproveTarget(null);
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const reasonMutation = useMutation({
    mutationFn: ({ id, action, reason }: { id: number; action: 'reject' | 'takedown'; reason: string }) =>
      action === 'reject' ? rejectSubmission(id, reason) : takedownSubmission(id, reason),
    onSuccess: (_result, vars) => {
      message.success(vars.action === 'reject' ? '投稿已驳回，原图已清理' : '投稿已下架，关联图片已停用');
      setReasonTarget(null);
      setReason('');
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  return (
    <div className="admin-page admin-page--scroll">
      <PageHeader
        title="投稿审核"
        description="用户上传共享的图片先审后发；审核通过后创建公开图片并在后台生成缩略图与模糊占位，驳回或撤回会清理存储对象。"
        extra={
          <Button icon={<ReloadOutlined />} onClick={() => void listQuery.refetch()} loading={listQuery.isFetching}>
            刷新
          </Button>
        }
      />

      <div className="page-toolbar">
        <Space wrap>
          <Typography.Text type="secondary">状态筛选</Typography.Text>
          <Select
            value={status}
            onChange={setStatus}
            style={{ width: 160 }}
            options={[
              { value: 'PENDING', label: '待审核' },
              { value: 'APPROVED', label: '已通过' },
              { value: 'REJECTED', label: '已驳回' },
              { value: 'REVOKED', label: '已撤回/下架' },
              { value: '', label: '全部' },
            ]}
          />
          <Typography.Text type="secondary">共 {submissions.length} 条</Typography.Text>
        </Space>
      </div>

      <Table<SubmissionView>
        rowKey="id"
        loading={listQuery.isLoading}
        dataSource={submissions}
        pagination={{ pageSize: 20, showSizeChanger: true, showTotal: (total) => `共 ${total} 条` }}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 72 },
          {
            title: '预览',
            dataIndex: 'previewUrl',
            width: 92,
            render: (url: string | null, row) =>
              url ? (
                <img
                  src={url}
                  alt={row.title}
                  style={{ width: 64, height: 64, objectFit: 'cover', borderRadius: 6, cursor: 'pointer' }}
                  onClick={() => setPreview(row)}
                />
              ) : (
                <Typography.Text type="secondary">—</Typography.Text>
              ),
          },
          {
            title: '标题 / 说明',
            dataIndex: 'title',
            render: (title: string, row) => (
              <div>
                <div style={{ fontWeight: 600 }}>{title}</div>
                {row.notes ? <Typography.Text type="secondary">{row.notes}</Typography.Text> : null}
              </div>
            ),
          },
          { title: '投稿用户', dataIndex: 'userId', width: 100 },
          {
            title: '尺寸 / 大小',
            key: 'size',
            width: 150,
            render: (_: unknown, row) => `${row.width}×${row.height} · ${(row.fileSize / 1024).toFixed(0)} KB`,
          },
          {
            title: '状态',
            dataIndex: 'status',
            width: 120,
            render: (value: string) => {
              const meta = STATUS_META[value] ?? { label: value, color: 'default' };
              return <Tag color={meta.color}>{meta.label}</Tag>;
            },
          },
          {
            title: '审核备注',
            dataIndex: 'reviewReason',
            render: (reason: string | null, row) => (
              <div>
                {reason ? <Typography.Text type="secondary">{reason}</Typography.Text> : '—'}
                {row.imageId ? <div style={{ fontSize: 12 }}>图片 #{row.imageId}</div> : null}
              </div>
            ),
          },
          { title: '投稿时间', dataIndex: 'createdAt', width: 170, render: (v: string | null) => formatDateTime(v) },
          {
            title: '操作',
            key: 'actions',
            width: 220,
            render: (_: unknown, row) => (
              <Space size={4}>
                <Button
                  size="small"
                  icon={<EyeOutlined />}
                  onClick={() => setPreview(row)}
                  disabled={!row.previewUrl}
                >
                  预览
                </Button>
                {row.status === 'PENDING' ? (
                  <>
                    <Button
                      size="small"
                      type="primary"
                      icon={<CheckOutlined />}
                      onClick={() => {
                        approveForm.setFieldsValue({ title: row.title, categoryId: row.categoryId ?? undefined });
                        setApproveTarget(row);
                      }}
                    >
                      通过
                    </Button>
                    <Button
                      size="small"
                      danger
                      icon={<CloseOutlined />}
                      onClick={() => {
                        setReason('');
                        setReasonTarget({ item: row, action: 'reject' });
                      }}
                    >
                      驳回
                    </Button>
                  </>
                ) : null}
                {row.status === 'APPROVED' ? (
                  <Button
                    size="small"
                    danger
                    icon={<StopOutlined />}
                    onClick={() => {
                      setReason('');
                      setReasonTarget({ item: row, action: 'takedown' });
                    }}
                  >
                    下架
                  </Button>
                ) : null}
              </Space>
            ),
          },
        ]}
      />

      <Modal title="投稿预览" open={!!preview} onCancel={() => setPreview(null)} footer={null} width={720}>
        {preview ? (
          <div style={{ display: 'grid', gap: 12 }}>
            {preview.previewUrl ? (
              <img
                src={preview.previewUrl}
                alt={preview.title}
                style={{ maxWidth: '100%', maxHeight: '60vh', objectFit: 'contain', display: 'block', margin: '0 auto' }}
              />
            ) : null}
            <Typography.Text>
              #{preview.id} · 用户 {preview.userId} · {preview.width}×{preview.height} · SHA-256{' '}
              {preview.sha256.slice(0, 16)}…
            </Typography.Text>
            <Typography.Paragraph>{preview.notes || '（无投稿说明）'}</Typography.Paragraph>
          </div>
        ) : null}
      </Modal>

      <Modal
        title={`审核通过 · 投稿 #${approveTarget?.id ?? ''}`}
        open={!!approveTarget}
        onCancel={() => setApproveTarget(null)}
        onOk={() => void approveForm.validateFields().then((values) => {
          if (!approveTarget) return;
          approveMutation.mutate({
            id: approveTarget.id,
            body: { title: values.title, categoryId: values.categoryId ?? null },
          });
        })}
        confirmLoading={approveMutation.isPending}
        okText="通过并发布"
      >
        <Form form={approveForm} layout="vertical">
          <Form.Item name="title" label="公开展示标题" rules={[{ required: true, message: '请填写标题' }]}>
            <Input maxLength={200} />
          </Form.Item>
          <Form.Item name="categoryId" label="二级分类（可修正）">
            <Select
              allowClear
              placeholder="选择分类"
              options={leafCategories.map((c) => ({ value: c.id, label: c.name }))}
            />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title={reasonTarget?.action === 'reject' ? `驳回投稿 #${reasonTarget.item.id}` : `下架投稿 #${reasonTarget?.item.id ?? ''}`}
        open={!!reasonTarget}
        onCancel={() => setReasonTarget(null)}
        onOk={() => {
          if (!reasonTarget) return;
          reasonMutation.mutate({ id: reasonTarget.item.id, action: reasonTarget.action, reason });
        }}
        confirmLoading={reasonMutation.isPending}
        okText="确认"
        okButtonProps={{ danger: true }}
      >
        <Input.TextArea
          rows={3}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          placeholder={reasonTarget?.action === 'reject' ? '填写驳回原因（可选）' : '填写下架原因（可选）'}
          maxLength={255}
        />
      </Modal>
    </div>
  );
}
