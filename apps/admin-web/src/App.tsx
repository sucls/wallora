import { Button, Result } from "antd";
import { useEffect } from "react";
import { Route, Routes, useNavigate } from "react-router-dom";
import AdminLayout from "./layouts/AdminLayout";
import CategoriesPage from "./pages/content/CategoriesPage";
import HomeHeroPage from "./pages/content/HomeHeroPage";
import ImagesPage from "./pages/content/ImagesPage";
import SubmissionsPage from "./pages/content/SubmissionsPage";
import TagsPage from "./pages/content/TagsPage";
import TitleLexiconPage from "./pages/content/TitleLexiconPage";
import DashboardPage from "./pages/dashboard/DashboardPage";
import BatchesPage from "./pages/ingest/BatchesPage";
import ChecksPage from "./pages/ingest/ChecksPage";
import SourcesPage from "./pages/ingest/SourcesPage";
import LoginPage from "./pages/login/LoginPage";
import { HomeRedirect, PermissionRoute } from "./routes/PermissionRoute";
import RequireAdmin from "./routes/RequireAdmin";
import AccessTokensPage from "./pages/system/AccessTokensPage";
import ReleasesPage from "./pages/system/ReleasesPage";
import RolesPage from "./pages/system/RolesPage";
import StoragePage from "./pages/system/StoragePage";
import UsersPage from "./pages/system/UsersPage";

function NotFoundPage() {
  const navigate = useNavigate();
  return (
    <Result
      status="404"
      title="页面不存在"
      subTitle="你访问的地址没有对应的页面，可能已被移动或输入有误。"
      extra={
        <Button
          type="primary"
          onClick={() => navigate("/dashboard", { replace: true })}
        >
          返回工作台
        </Button>
      }
    />
  );
}

export default function App() {
  const navigate = useNavigate();

  useEffect(() => {
    const onUnauthorized = () => navigate("/login", { replace: true });
    window.addEventListener("wallora:unauthorized", onUnauthorized);
    return () =>
      window.removeEventListener("wallora:unauthorized", onUnauthorized);
  }, [navigate]);

  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireAdmin />}>
        <Route element={<AdminLayout />}>
          <Route index element={<HomeRedirect />} />
          <Route
            path="/dashboard"
            element={
              <PermissionRoute permissions={["dashboard:view"]}>
                <DashboardPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/images"
            element={
              <PermissionRoute permissions={["images:read"]}>
                <ImagesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/categories"
            element={
              <PermissionRoute permissions={["categories:manage"]}>
                <CategoriesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/tags"
            element={
              <PermissionRoute permissions={["tags:manage"]}>
                <TagsPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/title-lexicon"
            element={
              <PermissionRoute permissions={["title-lexicon:manage"]}>
                <TitleLexiconPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/home-hero"
            element={
              <PermissionRoute permissions={["home:manage"]}>
                <HomeHeroPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/content/submissions"
            element={
              <PermissionRoute permissions={["images:write"]}>
                <SubmissionsPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/ingest/sources"
            element={
              <PermissionRoute permissions={["sources:manage"]}>
                <SourcesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/ingest/batches"
            element={
              <PermissionRoute permissions={["ingest:read", "ingest:run"]}>
                <BatchesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/ingest/checks"
            element={
              <PermissionRoute permissions={["ingest:checks-manage"]}>
                <ChecksPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/system/users"
            element={
              <PermissionRoute permissions={["users:manage"]}>
                <UsersPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/system/roles"
            element={
              <PermissionRoute permissions={["roles:manage"]}>
                <RolesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/system/storage"
            element={
              <PermissionRoute permissions={["storage:manage"]}>
                <StoragePage />
              </PermissionRoute>
            }
          />
          <Route
            path="/system/releases"
            element={
              <PermissionRoute permissions={["releases:manage"]}>
                <ReleasesPage />
              </PermissionRoute>
            }
          />
          <Route
            path="/system/access-tokens"
            element={
              <PermissionRoute permissions={[]}>
                <AccessTokensPage />
              </PermissionRoute>
            }
          />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>
    </Routes>
  );
}
