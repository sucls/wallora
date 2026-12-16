import { ReloadOutlined } from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Drawer, Empty, Space, Table, Tag, Typography, type TableProps } from 'antd';
import type { ItemView } from '../../services/ingest';
import { listBatchItems } from '../../services/ingest';
import { errorMessage, formatDateTime } from '../../shared/format';

interface Props {
  batchId: number | null;
  onClose: () => void;
}

const STAGE_LABELS: Record<string, string> = {
  DISCOVERED: '已发现',
  FETCHED: '已取回',
  NORMALIZED: '已规范化',
  STORED: '已存储',
  DERIVED: '已派生',
  TAGGED: '已打标',
  PENDING_REVIEW: '待审核',
  PUBLISHED: '已发布',
  REJECTED: '已驳回',
  FAILED: '失败',
};

const STATUS_META: Record<string, { label: string; color: string }> = {
  success: { label: '成功', color: 'green' },
  failed: { label: '失败', color: 'red' },
  skipped: { label: '跳过', color: 'default' },
  running: { label: '进行中', color: 'processing' },
};

export default function BatchItemsDrawer({ batchId, onClose }: Props) {
  const open = batchId !== null;
  const itemsQuery = useQuery({
    queryKey: ['batch-items', batchId],
    queryFn: () => listBatchItems(batchId as number),
    enabled: open,
    refetchInterval: open ? 10_000 : false,
  });
  const items = itemsQuery.data ?? [];
  const collectedImages = items.filter((item) => Boolean(item.thumbnailUrl));
  const failedCount = items.filter((item) => item.status === 'failed').length;
  const skippedCount = items.filter((item) => item.status === 'skipped').length;

  const columns: TableProps<ItemView>['columns'] = [
    {
      title: '素材 / 标题',
      key: 'title',
      width: 220,
      render: (_value, record) => (
        <div className="batch-log-title">
          <span className="cell-name">{record.title || record.externalId}</span>
          <span className="cell-sub mono">{record.externalId}</span>
        </div>
      ),
    },
    {
      title: '阶段',
      dataIndex: 'stage',
      key: 'stage',
      width: 90,
      render: (value: string | null | undefined) => (value ? STAGE_LABELS[value] ?? value : '—'),
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 86,
      render: (value: string) => {
        const meta = STATUS_META[value] ?? { label: value, color: 'default' };
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '尝试',
      dataIndex: 'attempts',
      key: 'attempts',
      width: 60,
      align: 'right',
    },
    {
      title: '失败原因',
      dataIndex: 'lastError',
      key: 'lastError',
      width: 220,
      render: (value: string | null | undefined) =>
        value ? (
          <Typography.Text type="danger" style={{ maxWidth: 210 }} ellipsis={{ tooltip: value }}>
            {value}
          </Typography.Text>
        ) : (
          <span className="cell-empty">—</span>
        ),
    },
    {
      title: '更新时间',
      dataIndex: 'updatedAt',
      key: 'updatedAt',
      width: 164,
      render: (value: string | null | undefined) => formatDateTime(value),
    },
  ];

  return (
    <Drawer
      open={open}
      onClose={onClose}
      size={940}
      title={batchId !== null ? `采集结果 · 批次 #${batchId}` : '采集结果'}
      extra={
        <Button
          size="small"
          icon={<ReloadOutlined />}
          onClick={() => void itemsQuery.refetch()}
          loading={itemsQuery.isFetching && !itemsQuery.isPending}
        >
          刷新
        </Button>
      }
    >
      {itemsQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="采集结果加载失败"
          description={errorMessage(itemsQuery.error)}
          style={{ marginBottom: 12 }}
          role="alert"
        />
      ) : null}

      <Space wrap size={8} className="batch-result-summary">
        <Tag color="blue">共 {items.length} 条</Tag>
        <Tag color="green">已采集图片 {collectedImages.length} 张</Tag>
        {skippedCount > 0 ? <Tag>跳过 {skippedCount}</Tag> : null}
        {failedCount > 0 ? <Tag color="red">失败 {failedCount}</Tag> : null}
      </Space>

      <div className="batch-section-title">
        采集到的图片
        <span className="detail-section-hint">缩略图为当前存储提供方签名地址，点击可打开原图</span>
      </div>
      {itemsQuery.isPending ? (
        <div className="batch-section-empty">正在加载采集结果…</div>
      ) : collectedImages.length === 0 ? (
        <Empty
          image={Empty.PRESENTED_IMAGE_SIMPLE}
          description="本次批次没有成功入库的图片"
          style={{ margin: '18px 0 22px' }}
        />
      ) : (
        <div className="batch-image-grid">
          {collectedImages.map((item) => (
            <a
              key={item.id}
              className={`batch-image-card batch-image-card--${item.status}`}
              href={item.thumbnailUrl ?? '#'}
              target="_blank"
              rel="noreferrer"
              title={item.title ?? item.externalId}
            >
              <div className="batch-image-thumb">
                <img src={item.thumbnailUrl ?? ''} alt={item.title ?? item.externalId} loading="lazy" />
                <span className="batch-image-state">
                  <Tag color={STATUS_META[item.status]?.color ?? 'default'} style={{ marginInlineEnd: 0 }}>
                    {STATUS_META[item.status]?.label ?? item.status}
                  </Tag>
                </span>
              </div>
              <div className="batch-image-meta">
                <span className="batch-image-title">{item.title || item.externalId}</span>
                <span className="batch-image-sub mono">#{item.imageId ?? '—'}</span>
              </div>
            </a>
          ))}
        </div>
      )}

      <div className="batch-section-title">
        处理日志
        <span className="detail-section-hint">逐条记录阶段、状态、尝试次数与失败原因</span>
      </div>
      <Table<ItemView>
        rowKey="id"
        size="small"
        columns={columns}
        dataSource={items}
        loading={itemsQuery.isPending}
        pagination={{ pageSize: 10, showSizeChanger: false, size: 'small', hideOnSinglePage: true }}
        scroll={{ x: 800 }}
        locale={{
          emptyText: itemsQuery.isPending ? (
            '加载中…'
          ) : (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description="该批次没有条目记录"
              style={{ margin: '20px 0' }}
            />
          ),
        }}
      />
    </Drawer>
  );
}
