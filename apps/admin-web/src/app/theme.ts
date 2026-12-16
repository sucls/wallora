import type { ThemeConfig } from 'antd';

const FONT_FAMILY =
  "-apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Helvetica Neue', Arial, sans-serif";

/** Ant Design 官方视觉基线 + 现代后台细节：品牌蓝 #1677ff、柔和灰底、白色卡片、8px 圆角。 */
export const themeConfig: ThemeConfig = {
  token: {
    colorPrimary: '#1677ff',
    colorInfo: '#1677ff',
    colorSuccess: '#16a34a',
    colorWarning: '#f59e0b',
    colorError: '#ef4444',
    colorBgLayout: '#f3f5f9',
    colorBgContainer: '#ffffff',
    colorLink: '#1677ff',
    colorTextSecondary: '#64748b',
    borderRadius: 8,
    borderRadiusLG: 12,
    controlHeight: 36,
    fontSize: 14,
    fontFamily: FONT_FAMILY,
    wireframe: false,
    boxShadowSecondary: '0 12px 32px rgba(15, 23, 42, 0.10)',
  },
  components: {
    Layout: {
      bodyBg: '#f3f5f9',
      headerBg: '#ffffff',
      headerHeight: 60,
      headerPadding: '0 24px',
      siderBg: '#0b1a33',
      triggerBg: '#102445',
    },
    Menu: {
      darkItemBg: 'transparent',
      darkSubMenuItemBg: 'transparent',
      darkItemColor: 'rgba(255, 255, 255, 0.68)',
      darkItemHoverColor: '#ffffff',
      darkItemHoverBg: 'rgba(255, 255, 255, 0.08)',
      darkItemSelectedBg: 'linear-gradient(90deg, #1677ff 0%, #4096ff 100%)',
      darkItemSelectedColor: '#ffffff',
      itemBorderRadius: 8,
      itemMarginInline: 10,
      itemHeight: 42,
      iconSize: 16,
      iconMarginInlineEnd: 12,
    },
    Table: {
      headerBg: '#f7f9fc',
      headerColor: '#475569',
      headerSplitColor: 'transparent',
      borderColor: '#eef1f6',
      rowHoverBg: '#f5f9ff',
      headerBorderRadius: 0,
      cellPaddingBlock: 12,
      cellPaddingInline: 14,
      footerBg: '#ffffff',
    },
    Card: {
      headerBg: 'transparent',
      headerFontSize: 15,
      paddingLG: 22,
    },
    Button: {
      fontWeight: 500,
      primaryShadow: '0 4px 12px rgba(22, 119, 255, 0.24)',
      defaultShadow: '0 1px 2px rgba(15, 23, 42, 0.04)',
    },
    Drawer: {
      paddingLG: 24,
    },
    Form: {
      labelColor: '#1e293b',
      itemMarginBottom: 20,
    },
    Segmented: {
      trackBg: '#eef1f6',
      itemSelectedBg: '#ffffff',
    },
    Modal: {
      borderRadiusLG: 14,
    },
    Tag: {
      borderRadiusSM: 6,
    },
  },
};
