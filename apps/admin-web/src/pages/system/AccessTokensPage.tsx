import { KeyOutlined, PlusOutlined, ReloadOutlined } from "@ant-design/icons";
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
  Modal,
  Row,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import { useMemo, useState } from "react";
import PageHeader from "../../components/PageHeader";
import {
  createAccessToken,
  listAccessTokenScopes,
  listAccessTokens,
  revokeAccessToken,
  type AccessTokenScopeDef,
  type AccessTokenView,
  type CreatedAccessToken,
} from "../../services/accessTokens";
import { errorMessage, formatDateTime } from "../../shared/format";

interface TokenFormValues {
  name: string;
  expiresInDays: number;
  scopes: string[];
}

const EXPIRES_OPTIONS = [
  { value: 7, label: "7 天" },
  { value: 30, label: "30 天" },
  { value: 90, label: "90 天" },
  { value: 365, label: "365 天" },
  { value: 0, label: "永不过期" },
];

function statusTag(status: string) {
  if (status === "active") return <Tag color="green">有效</Tag>;
  if (status === "expired") return <Tag>已过期</Tag>;
  if (status === "revoked") return <Tag color="red">已吊销</Tag>;
  return <Tag>{status}</Tag>;
}

/**
 * 个人访问凭证（PAT）：用于 Chrome 图片采集扩展与 APK 发布脚本等程序化访问。
 * 明文只在生成时展示一次；权限范围为当前账号角色权限的子集。
 */
export default function AccessTokensPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<TokenFormValues>();
  const [createOpen, setCreateOpen] = useState(false);
  const [created, setCreated] = useState<CreatedAccessToken | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);

  const tokensQuery = useQuery({
    queryKey: ["access-tokens"],
    queryFn: listAccessTokens,
  });
  const scopesQuery = useQuery({
    queryKey: ["access-token-scopes"],
    queryFn: listAccessTokenScopes,
  });
  const tokens = tokensQuery.data ?? [];
  const scopeDefs = scopesQuery.data ?? [];

  const scopeLabels = useMemo(
    () => new Map(scopeDefs.map((def) => [def.key, def.label])),
    [scopeDefs],
  );
  const groupedScopes = useMemo(() => {
    const groups = new Map<string, AccessTokenScopeDef[]>();
    for (const def of scopeDefs) {
      groups.set(def.group, [...(groups.get(def.group) ?? []), def]);
    }
    return [...groups.entries()];
  }, [scopeDefs]);

  const invalidate = () =>
    void queryClient.invalidateQueries({ queryKey: ["access-tokens"] });

  const createMutation = useMutation({
    mutationFn: createAccessToken,
    onSuccess: (result) => {
      setCreateOpen(false);
      setCreated(result);
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const revokeMutation = useMutation({
    mutationFn: revokeAccessToken,
    onSuccess: () => {
      message.success("已吊销访问凭证，使用该凭证的请求将立即失效");
      invalidate();
    },
    onError: (e) => message.error(errorMessage(e)),
    onSettled: () => setBusyId(null),
  });

  const openCreate = () => {
    form.resetFields();
    form.setFieldsValue({ expiresInDays: 90, scopes: [] });
    setCreateOpen(true);
  };

  const applyPreset = (preset: "extension" | "release") => {
    const scopes =
      preset === "extension" ? ["ingest:run"] : ["releases:manage"];
    const name =
      form.getFieldValue("name") ||
      (preset === "extension" ? "Chrome 扩展推送" : "APK 发布脚本");
    form.setFieldsValue({ name, scopes });
  };

  const submit = async () => {
    const values = await form.validateFields();
    createMutation.mutate({
      name: values.name.trim(),
      scopes: values.scopes,
      expiresInDays: values.expiresInDays,
    });
  };

  return (
    <div className="page-stack">
      <PageHeader
        title="访问凭证"
        description="生成个人访问凭证（Personal Access Token）用于 Chrome 图片采集扩展、APK 发布脚本等。凭证只在生成时显示一次，可随时吊销；登录管理端仍使用账号密码。"
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => {
                void tokensQuery.refetch();
                void scopesQuery.refetch();
              }}
              loading={tokensQuery.isFetching}
            >
              刷新
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              生成新凭证
            </Button>
          </Space>
        }
      />

      <Alert
        type="info"
        showIcon
        message="访问凭证通过 Authorization: Bearer <凭证> 调用管理接口"
        description={
          <div>
            <div>
              • Chrome 图片采集扩展：勾选「采集任务 →
              发起采集（ingest:run）」，在扩展设置中填入凭证；
            </div>
            <div>
              • APK 发布脚本：勾选「系统管理 →
              应用发布（releases:manage）」，传给 publish-mobile-update.mjs 的
              --token 或 .env 的 WALLORA_ADMIN_TOKEN；
            </div>
            <div>
              •
              权限范围始终不超过当前账号的角色权限；权限被回收或账号停用后凭证自动失效。
            </div>
          </div>
        }
      />

      <Card title="我的访问凭证" size="small">
        <Table<AccessTokenView>
          rowKey="id"
          loading={tokensQuery.isLoading}
          dataSource={tokens}
          pagination={{ pageSize: 10, hideOnSinglePage: true }}
          locale={{ emptyText: "还没有访问凭证，点击右上角「生成新凭证」创建" }}
          columns={[
            {
              title: "备注",
              key: "name",
              render: (_, row) => (
                <Space direction="vertical" size={0}>
                  <Typography.Text strong>{row.name}</Typography.Text>
                  <Typography.Text
                    type="secondary"
                    className="mono"
                    style={{ fontSize: 12 }}
                  >
                    {row.tokenPrefix}
                  </Typography.Text>
                </Space>
              ),
            },
            {
              title: "权限范围",
              dataIndex: "scopes",
              render: (scopes: string[]) => (
                <Space size={4} wrap>
                  {scopes.map((scope) => (
                    <Tag key={scope} title={scope}>
                      {scopeLabels.get(scope) ?? scope}
                    </Tag>
                  ))}
                </Space>
              ),
            },
            {
              title: "创建时间",
              dataIndex: "createdAt",
              width: 180,
              render: (value: string) => formatDateTime(value),
            },
            {
              title: "有效期至",
              dataIndex: "expiresAt",
              width: 180,
              render: (value?: string | null) =>
                value ? formatDateTime(value) : "永不过期",
            },
            {
              title: "最近使用",
              dataIndex: "lastUsedAt",
              width: 180,
              render: (value?: string | null) =>
                value ? formatDateTime(value) : "从未使用",
            },
            {
              title: "状态",
              dataIndex: "status",
              width: 96,
              render: (status: string) => statusTag(status),
            },
            {
              title: "操作",
              key: "actions",
              width: 90,
              render: (_, row) =>
                row.status === "revoked" ? (
                  <Typography.Text type="secondary">—</Typography.Text>
                ) : (
                  <Button
                    size="small"
                    type="link"
                    danger
                    loading={busyId === row.id && revokeMutation.isPending}
                    onClick={() => {
                      Modal.confirm({
                        title: `吊销访问凭证「${row.name}」？`,
                        content:
                          "吊销后使用该凭证的扩展或脚本会立即收到 401，且无法恢复，只能重新生成。",
                        okText: "确认吊销",
                        okButtonProps: { danger: true },
                        onOk: () => {
                          setBusyId(row.id);
                          revokeMutation.mutate(row.id);
                        },
                      });
                    }}
                  >
                    吊销
                  </Button>
                ),
            },
          ]}
        />
      </Card>

      <Modal
        title="生成新访问凭证"
        open={createOpen}
        onCancel={() => setCreateOpen(false)}
        onOk={() => void submit()}
        okText="生成凭证"
        confirmLoading={createMutation.isPending}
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
        <Form
          form={form}
          layout="vertical"
          initialValues={{ expiresInDays: 90, scopes: [] }}
        >
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="name"
                label="备注（用途）"
                rules={[
                  {
                    required: true,
                    message: "请输入备注，如「Chrome 扩展推送」",
                  },
                  { max: 80, message: "备注不超过 80 个字符" },
                ]}
              >
                <Input
                  placeholder="例如：Chrome 扩展推送 / APK 发布脚本"
                  maxLength={80}
                />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="expiresInDays"
                label="有效期"
                rules={[{ required: true }]}
              >
                <Select options={EXPIRES_OPTIONS} />
              </Form.Item>
            </Col>
          </Row>

          <Form.Item label="快捷预设">
            <Space wrap>
              <Button size="small" onClick={() => applyPreset("extension")}>
                Chrome 扩展推送（ingest:run）
              </Button>
              <Button size="small" onClick={() => applyPreset("release")}>
                APK 发布脚本（releases:manage）
              </Button>
            </Space>
          </Form.Item>

          <Form.Item
            name="scopes"
            label="权限范围（Scopes）"
            rules={[
              {
                validator: (_, value?: string[]) =>
                  value && value.length > 0
                    ? Promise.resolve()
                    : Promise.reject(new Error("至少选择一个权限范围")),
              },
            ]}
          >
            {groupedScopes.length === 0 ? (
              <Alert
                type="warning"
                showIcon
                message="当前账号没有可授予的管理端权限，请先在角色管理中分配权限点"
              />
            ) : (
              <Checkbox.Group style={{ width: "100%" }}>
                <Space direction="vertical" size={10} style={{ width: "100%" }}>
                  {groupedScopes.map(([group, defs]) => (
                    <div key={group}>
                      <Typography.Text strong style={{ fontSize: 12 }}>
                        {group}
                      </Typography.Text>
                      <div
                        style={{
                          display: "grid",
                          gridTemplateColumns:
                            "repeat(auto-fill, minmax(280px, 1fr))",
                          gap: 6,
                          marginTop: 6,
                        }}
                      >
                        {defs.map((def) => (
                          <Checkbox key={def.key} value={def.key}>
                            <span style={{ fontWeight: 600 }}>{def.label}</span>{" "}
                            <code style={{ fontSize: 11 }}>{def.key}</code>
                            <div
                              style={{ color: "var(--muted)", fontSize: 11 }}
                            >
                              {def.description}
                            </div>
                          </Checkbox>
                        ))}
                      </div>
                    </div>
                  ))}
                </Space>
              </Checkbox.Group>
            )}
          </Form.Item>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            凭证权限不会超过当前账号的角色权限；后续角色权限被收回时，凭证对应权限同步失效。
          </Typography.Text>
        </Form>
      </Modal>

      <Modal
        title="访问凭证已生成"
        open={Boolean(created)}
        onCancel={() => setCreated(null)}
        footer={
          <Button type="primary" onClick={() => setCreated(null)}>
            我已保存，关闭
          </Button>
        }
        maskClosable={false}
        width={640}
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
        {created && (
          <Space direction="vertical" size={12} style={{ width: "100%" }}>
            <Alert
              type="warning"
              showIcon
              message="请立即复制并妥善保存，关闭此窗口后将无法再次查看完整凭证。"
            />
            <div>
              <Typography.Text type="secondary">备注：</Typography.Text>
              <Typography.Text strong>{created.token.name}</Typography.Text>
              <Typography.Text type="secondary" style={{ marginLeft: 12 }}>
                有效期：
              </Typography.Text>
              <Typography.Text>
                {created.token.expiresAt
                  ? formatDateTime(created.token.expiresAt)
                  : "永不过期"}
              </Typography.Text>
            </div>
            <div
              style={{
                padding: 12,
                border: "1px solid var(--border, #d9d9d9)",
                borderRadius: 8,
                wordBreak: "break-all",
                background: "var(--panel, #fafafa)",
              }}
            >
              <Typography.Paragraph
                copyable={{
                  text: created.plainToken,
                  tooltips: ["复制", "已复制"],
                }}
                className="mono"
                style={{ margin: 0, wordBreak: "break-all" }}
              >
                {created.plainToken}
              </Typography.Paragraph>
            </div>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              <KeyOutlined /> Chrome 扩展：设置 → 访问凭证粘贴使用；APK
              发布脚本：
              <code> --token {created.token.tokenPrefix}…</code> 或写入 .env 的
              <code> WALLORA_ADMIN_TOKEN</code>
              。测试连通后可点击列表中的「吊销」立即失效。
            </Typography.Text>
          </Space>
        )}
      </Modal>
    </div>
  );
}
