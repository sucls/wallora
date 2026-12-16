import {
  ApiOutlined,
  ApartmentOutlined,
  CheckCircleOutlined,
  HistoryOutlined,
  ReloadOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import {
  Alert,
  Badge,
  Button,
  Card,
  Col,
  Empty,
  Row,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useMemo, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import PageHeader from '../../components/PageHeader';
import { listCategories } from '../../services/categories';
import { listBatches, type BatchView } from '../../services/ingest';
import { listSources, type SourceView } from '../../services/sources';
import { errorMessage, formatDateTime } from '../../shared/format';
import { SOURCE_TYPE_LABELS } from '../ingest/configTemplates';

const TYPE_COLORS: Record<string, string> = {
  api: 'geekblue',
  site: 'cyan',
  upload: 'purple',
  directory: 'gold',
  generate: 'magenta',
};

interface StatItem {
  label: string;
  value: number;
  unit: string;
  hint: string;
  icon: ReactNode;
  tone: 'blue' | 'cyan' | 'green' | 'red';
}

function StatCards({ items }: { items: StatItem[] }) {
  return (
    <Row gutter={[16, 16]} className="stat-grid">
      {items.map((item) => (
        <Col xs={12} xl={6} key={item.label}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">{item.label}</div>
                <div className={`stat-value ${item.tone === 'red' && item.value > 0 ? 'stat-value--danger' : ''}`}>
                  {item.value}
                  <span className="stat-unit">{item.unit}</span>
                </div>
                <div className="stat-hint">{item.hint}</div>
              </div>
              <span className={`stat-icon stat-icon--${item.tone}`}>{item.icon}</span>
            </div>
          </Card>
        </Col>
      ))}
    </Row>
  );
}

function RecentBatches({ batches, onMore }: { batches: BatchView[]; onMore: () => void }) {
  const columns: TableProps<BatchView>['columns'] = [
    {
      title: '批次',
      dataIndex: 'id',
      key: 'id',
      width: 68,
      render: (value: number) => <Typography.Text strong>#{value}</Typography.Text>,
    },
    {
      title: '触发',
      dataIndex: 'trigger',
      key: 'trigger',
      width: 72,
      render: (value: string) => <Tag>{value === 'schedule' ? '定时' : value === 'manual' ? '手工' : value}</Tag>,
    },
    { title: '发现', dataIndex: 'discovered', key: 'discovered', width: 60, align: 'right' },
    {
      title: '入库',
      dataIndex: 'fetched',
      key: 'fetched',
      width: 60,
      align: 'right',
      render: (value: number) => <Typography.Text strong>{value}</Typography.Text>,
    },
    {
      title: '失败',
      dataIndex: 'failed',
      key: 'failed',
      width: 60,
      align: 'right',
      render: (value: number) =>
        value > 0 ? <Typography.Text type="danger">{value}</Typography.Text> : <span className="cell-empty">0</span>,
    },
    {
      title: '开始时间',
      dataIndex: 'startedAt',
      key: 'startedAt',
      width: 158,
      render: (value: string | undefined) => (
        <Typography.Text type="secondary" style={{ fontSize: 12.5, fontVariantNumeric: 'tabular-nums' }}>
          {formatDateTime(value)}
        </Typography.Text>
      ),
    },
  ];
  return (
    <Card
      className="dash-card"
      title="最近采集批次"
      extra={
        <Button type="link" size="small" onClick={onMore} style={{ paddingInline: 0 }}>
          全部批次
        </Button>
      }
      styles={{ body: { padding: 0 } }}
    >
      <Table<BatchView>
        rowKey="id"
        size="small"
        columns={columns}
        dataSource={batches.slice(0, 6)}
        pagination={false}
        scroll={{ x: 540 }}
        locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有采集批次" /> }}
      />
    </Card>
  );
}

function SourceHealth({ sources, onManage }: { sources: SourceView[]; onManage: () => void }) {
  return (
    <Card
      className="dash-card"
      title="图源状态"
      extra={
        <Button type="link" size="small" onClick={onManage} style={{ paddingInline: 0 }}>
          管理图源
        </Button>
      }
      styles={{ body: { padding: '8px 20px 14px' } }}
    >
      {sources.length === 0 ? (
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有图源" style={{ margin: '28px 0' }} />
      ) : (
        <ul className="dash-source-list">
          {sources.map((source) => (
            <li key={source.id} className="dash-source-item">
              <div className="dash-source-main">
                <span className="dash-source-name" title={source.name}>
                  {source.name}
                </span>
                <div className="dash-source-sub">
                  <Tag color={TYPE_COLORS[source.adapterType] ?? 'default'} style={{ marginInlineEnd: 6 }}>
                    {SOURCE_TYPE_LABELS[source.adapterType] ?? source.adapterType}
                  </Tag>
                  <span>{source.lastSyncAt ? `上次采集 ${formatDateTime(source.lastSyncAt)}` : '从未采集'}</span>
                </div>
              </div>
              <Badge status={source.enabled ? 'success' : 'default'} text={source.enabled ? '启用' : '停用'} />
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

/** 工作台：用现有管理端接口汇总图源、批次与分类概况，作为登录后的默认落地页。 */
export default function DashboardPage() {
  const navigate = useNavigate();
  const sourcesQuery = useQuery({ queryKey: ['sources'], queryFn: listSources });
  const batchesQuery = useQuery({ queryKey: ['batches'], queryFn: listBatches });
  const categoriesQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });

  const sources = sourcesQuery.data ?? [];
  const batches = batchesQuery.data ?? [];
  const categories = categoriesQuery.data ?? [];

  const stats = useMemo<StatItem[]>(() => {
    const enabled = sources.filter((item) => item.enabled).length;
    const running = batches.filter((item) => !item.finishedAt).length;
    const stored = batches.reduce((sum, item) => sum + item.fetched, 0);
    const roots = categories.filter((item) => item.parentId == null).length;
    return [
      {
        label: '图源',
        value: sources.length,
        unit: '个',
        hint: `启用 ${enabled} · 停用 ${sources.length - enabled}`,
        icon: <ApiOutlined />,
        tone: 'blue',
      },
      {
        label: '采集批次',
        value: batches.length,
        unit: '批',
        hint: running > 0 ? `进行中 ${running}` : '当前无进行中批次',
        icon: <HistoryOutlined />,
        tone: 'cyan',
      },
      {
        label: '累计入库',
        value: stored,
        unit: '张',
        hint: `共发现 ${batches.reduce((sum, item) => sum + item.discovered, 0)} 条`,
        icon: <CheckCircleOutlined />,
        tone: 'green',
      },
      {
        label: '分类',
        value: roots,
        unit: '个类目',
        hint: `二级分类 ${categories.length - roots} 个`,
        icon: <ApartmentOutlined />,
        tone: 'blue',
      },
    ];
  }, [sources, batches, categories]);

  const queries = [sourcesQuery, batchesQuery, categoriesQuery];
  const failed = queries.find((query) => query.isError);
  const refreshing = queries.some((query) => query.isFetching && !query.isPending);
  const refetchAll = () => queries.forEach((query) => void query.refetch());

  return (
    <div className="admin-page admin-page--scroll" aria-labelledby="dashboard-title">
      <PageHeader
        title="工作台"
        titleId="dashboard-title"
        description="一览图源接入、采集进度与分类结构，数据实时取自现有管理接口。"
        extra={
          <>
            <Button icon={<ReloadOutlined />} onClick={refetchAll} loading={refreshing}>
              刷新
            </Button>
            <Button type="primary" icon={<ThunderboltOutlined />} onClick={() => navigate('/ingest/batches')}>
              运行采集
            </Button>
          </>
        }
      />

      {failed ? (
        <Alert
          type="error"
          showIcon
          title="部分概览数据加载失败"
          description={errorMessage(failed.error)}
          action={
            <Button size="small" onClick={refetchAll}>
              重试
            </Button>
          }
          style={{ marginBottom: 16 }}
          role="alert"
        />
      ) : null}

      <StatCards items={stats} />

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={15}>
          <RecentBatches batches={batches} onMore={() => navigate('/ingest/batches')} />
        </Col>
        <Col xs={24} xl={9}>
          <SourceHealth sources={sources} onManage={() => navigate('/ingest/sources')} />
        </Col>
      </Row>
    </div>
  );
}
