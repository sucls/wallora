import {
  CloudUploadOutlined,
  ReloadOutlined,
  RollbackOutlined,
} from "@ant-design/icons";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  App,
  Button,
  Card,
  Checkbox,
  Col,
  Form,
  Input,
  InputNumber,
  Modal,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import { useState } from "react";
import PageHeader from "../../components/PageHeader";
import {
  fetchReleases,
  publishRelease,
  unpublishRelease,
  uploadRelease,
  type AdminAppRelease,
} from "../../services/releases";
import { errorMessage, formatDateTime } from "../../shared/format";
import { formatBytes } from "../../services/storage";

interface UploadFormValues {
  versionName: string;
  versionCode: number;
  notes?: string;
  forceUpdate: boolean;
  minVersionCode: number;
  publish: boolean;
  channel: string;
}

/** 从常见 APK 文件名（如 wallora-0.1.9+10.apk）自动回填版本名与 versionCode。 */
function parseVersionFromFileName(
  name: string,
): { versionName: string; versionCode: number } | null {
  const match = name.match(/(\d+\.\d+(?:\.\d+){0,2})\s*\+\s*(\d+)/);
  if (!match) return null;
  const versionCode = Number(match[2]);
  if (!Number.isFinite(versionCode) || versionCode <= 0) return null;
  return { versionName: match[1], versionCode };
}

/** 应用发布后台化：上传 APK、发布 / 下线 / 切换历史版本；清单与安装包由后端动态下发。 */
export default function ReleasesPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<UploadFormValues>();
  const [uploadOpen, setUploadOpen] = useState(false);
  const [file, setFile] = useState<File | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);

  const listQuery = useQuery({
    queryKey: ["admin-releases"],
    queryFn: fetchReleases,
  });
  const releases = listQuery.data ?? [];

  const invalidate = () =>
    void queryClient.invalidateQueries({ queryKey: ["admin-releases"] });

  const uploadMutation = useMutation({
    mutationFn: uploadRelease,
    onSuccess: (created) => {
      message.success(
        `已上传 ${created.versionName} (${created.versionCode})，${created.status === "PUBLISHED" ? "已发布" : "仅归档"}`,
      );
      setUploadOpen(false);
      setFile(null);
      form.resetFields();
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const stateMutation = useMutation({
    mutationFn: async (input: {
      id: number;
      action: "publish" | "unpublish";
    }) => {
      if (input.action === "unpublish")
        return unpublishRelease(input.id).then(() => null);
      return publishRelease(input.id);
    },
    onSuccess: (result, input) => {
      message.success(
        input.action === "unpublish"
          ? "已下线当前发布版本，客户端将不再收到更新提示"
          : `已发布 ${result?.versionName} (${result?.versionCode})`,
      );
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
    onSettled: () => setBusyId(null),
  });

  const current = releases.find((item) => item.status === "PUBLISHED");
  const versionCodeSuggestion =
    releases.reduce((max, item) => Math.max(max, item.versionCode), 0) + 1;

  const submit = async () => {
    const values = await form.validateFields();
    if (!file) {
      message.warning("请选择 APK 文件");
      return;
    }
    uploadMutation.mutate({
      file,
      versionName: values.versionName,
      versionCode: values.versionCode,
      notes: values.notes ?? "",
      forceUpdate: values.forceUpdate,
      minVersionCode: values.minVersionCode,
      publish: values.publish,
      channel: values.channel || "default",
    });
  };

  return (
    <div className="admin-page admin-page--scroll">
      <PageHeader
        title="应用发布"
        description="管理安卓 APK 版本与发布状态；版本清单与安装包由后端动态提供，nginx 仅作反向代理，不再托管静态更新目录。"
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void listQuery.refetch()}
              loading={listQuery.isFetching}
            >
              刷新
            </Button>
            <Button
              type="primary"
              icon={<CloudUploadOutlined />}
              onClick={() => {
                form.resetFields();
                form.setFieldsValue({
                  versionCode: versionCodeSuggestion,
                  forceUpdate: false,
                  minVersionCode: 0,
                  publish: true,
                  channel: "default",
                });
                setFile(null);
                setUploadOpen(true);
              }}
            >
              上传 APK
            </Button>
          </Space>
        }
      />

      <Alert
        type="info"
        showIcon
        title={
          current
            ? `当前发布：${current.versionName} (versionCode ${current.versionCode}) · ${formatBytes(current.size)} · SHA-256 ${current.sha256.slice(0, 16)}…`
            : "当前无已发布版本：客户端检查更新将返回 404，不会收到更新提示。"
        }
        description={
          current
            ? `兼容清单 /wallora-update/latest.json 与旧版下载路径 /wallora-update/wallora-android.apk 已自动指向该版本；历史版本可切换分发（回退仅对尚未升级的用户生效）。${
                current.forceUpdate ? " 已开启强制更新标记。" : ""
              }`
            : "上传 APK 时勾选「立即发布」或点击历史版本的「发布 / 回退分发」即可恢复分发。"
        }
      />

      <Card title="发布版本列表" size="small">
        <Table<AdminAppRelease>
          rowKey="id"
          loading={listQuery.isLoading}
          dataSource={releases}
          pagination={{ pageSize: 12, showSizeChanger: true }}
          columns={[
            {
              title: "状态",
              dataIndex: "status",
              width: 110,
              render: (status: string) =>
                status === "PUBLISHED" ? (
                  <Tag color="green">已发布</Tag>
                ) : (
                  <Tag>已归档</Tag>
                ),
            },
            {
              title: "版本",
              dataIndex: "versionName",
              render: (name: string, row) => (
                <Space orientation="vertical" size={0}>
                  <Typography.Text strong>
                    {name} ({row.versionCode})
                  </Typography.Text>
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {row.platform} / {row.channel}
                  </Typography.Text>
                </Space>
              ),
            },
            {
              title: "大小",
              dataIndex: "size",
              width: 110,
              render: (size: number) => formatBytes(size),
            },
            {
              title: "更新说明",
              dataIndex: "notes",
              ellipsis: true,
            },
            {
              title: "策略",
              width: 140,
              render: (_, row) => (
                <Space size={4} wrap>
                  {row.forceUpdate && <Tag color="orange">强制更新</Tag>}
                  {row.minVersionCode > 0 && (
                    <Tag color="blue">最低 {row.minVersionCode}</Tag>
                  )}
                  {!row.forceUpdate && row.minVersionCode === 0 && (
                    <Typography.Text type="secondary">可选更新</Typography.Text>
                  )}
                </Space>
              ),
            },
            {
              title: "发布时间",
              dataIndex: "publishedAt",
              width: 180,
              render: (value?: string | null) => formatDateTime(value),
            },
            {
              title: "操作",
              key: "actions",
              width: 260,
              render: (_, row) => (
                <Space size={6} wrap>
                  <a href={row.downloadUrl} target="_blank" rel="noreferrer">
                    下载
                  </a>
                  {row.status !== "PUBLISHED" && (
                    <Button
                      size="small"
                      type="link"
                      icon={
                        current && row.versionCode < current.versionCode ? (
                          <RollbackOutlined />
                        ) : undefined
                      }
                      title={
                        current && row.versionCode < current.versionCode
                          ? "回退分发：仅对尚未升级的用户生效；已升级用户需上传更高 versionCode 的新包"
                          : undefined
                      }
                      loading={busyId === row.id && stateMutation.isPending}
                      onClick={() => {
                        setBusyId(row.id);
                        stateMutation.mutate({ id: row.id, action: "publish" });
                      }}
                    >
                      {current && row.versionCode < current.versionCode
                        ? "回退分发"
                        : "发布"}
                    </Button>
                  )}
                  {row.status === "PUBLISHED" && (
                    <Button
                      size="small"
                      type="link"
                      danger
                      loading={busyId === row.id && stateMutation.isPending}
                      onClick={() => {
                        Modal.confirm({
                          title: `下线 ${row.versionName} (${row.versionCode})？`,
                          content:
                            "下线后客户端检查更新将返回 404，已安装用户仍可正常使用。",
                          okText: "确认下线",
                          okButtonProps: { danger: true },
                          onOk: () => {
                            setBusyId(row.id);
                            stateMutation.mutate({
                              id: row.id,
                              action: "unpublish",
                            });
                          },
                        });
                      }}
                    >
                      下线
                    </Button>
                  )}
                </Space>
              ),
            },
          ]}
        />
      </Card>

      <Modal
        title="上传 APK 版本"
        open={uploadOpen}
        onCancel={() => setUploadOpen(false)}
        onOk={() => void submit()}
        okText="上传"
        confirmLoading={uploadMutation.isPending}
        destroyOnHidden
        width={820}
        centered
        styles={{
          body: {
            maxHeight: "calc(100vh - 210px)",
            overflowY: "auto",
            overflowX: "hidden",
            paddingRight: 6,
            overscrollBehavior: "contain",
          },
        }}
      >
        <Alert
          style={{ marginBottom: 12 }}
          type="warning"
          showIcon
          title="versionCode 必须严格大于历史最大版本，避免已安装用户降级；上传后会自动校验 APK 包与 SHA-256。"
        />
        <Typography.Paragraph
          type="secondary"
          style={{ fontSize: 12, marginBottom: 12 }}
        >
          生成 APK 后可在项目根目录运行{" "}
          <code>
            node tools/publish-mobile-update.mjs --build --notes "更新说明"
          </code>{" "}
          一键构建并提交到后台（自动读取 pubspec 版本与最新
          APK）；也可以直接在此手动上传。
        </Typography.Paragraph>
        <Form
          form={form}
          layout="vertical"
          initialValues={{
            versionCode: versionCodeSuggestion,
            publish: true,
            channel: "default",
          }}
        >
          <Form.Item label="APK 文件" required style={{ marginBottom: 12 }}>
            <input
              type="file"
              accept=".apk,application/vnd.android.package-archive"
              onChange={(e) => {
                const selected = e.target.files?.[0] ?? null;
                setFile(selected);
                if (selected) {
                  const parsed = parseVersionFromFileName(selected.name);
                  if (parsed) form.setFieldsValue(parsed);
                }
              }}
            />
            {file && (
              <Typography.Text
                type="secondary"
                style={{ fontSize: 12, marginTop: 4, display: "block" }}
              >
                {file.name} · {formatBytes(file.size)}
              </Typography.Text>
            )}
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="versionName"
                label="版本名（versionName）"
                rules={[{ required: true, message: "请输入版本名，如 0.1.9" }]}
              >
                <Input placeholder="0.1.9" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="versionCode"
                label="版本号（versionCode）"
                rules={[{ required: true, message: "请输入 versionCode" }]}
              >
                <InputNumber
                  min={1}
                  max={2147483647}
                  style={{ width: "100%" }}
                />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="channel" label="渠道" initialValue="default">
                <Input placeholder="default" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="minVersionCode"
                label="最低兼容 versionCode（0 表示不启用）"
                initialValue={0}
              >
                <InputNumber
                  min={0}
                  max={2147483647}
                  style={{ width: "100%" }}
                />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item name="notes" label="更新说明">
            <Input.TextArea rows={3} placeholder="本次更新内容" />
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="forceUpdate" valuePropName="checked">
                <Checkbox>强制更新（新版客户端读取清单后生效）</Checkbox>
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="publish" valuePropName="checked">
                <Checkbox>
                  上传后立即发布（取消勾选则仅归档，后续可发布 / 回退分发）
                </Checkbox>
              </Form.Item>
            </Col>
          </Row>
        </Form>
      </Modal>
    </div>
  );
}
