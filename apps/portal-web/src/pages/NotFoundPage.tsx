import { Link } from 'react-router-dom';
import { Compass } from 'lucide-react';

export default function NotFoundPage() {
  return (
    <div className="page">
      <div className="state-panel state-panel--locked">
        <span className="state-icon">
          <Compass size={26} />
        </span>
        <h2>这一页走丢了</h2>
        <p>你访问的地址没有对应的页面，可能已被移动或输入有误。</p>
        <div className="state-actions">
          <Link to="/" className="btn btn-primary">
            回到首页
          </Link>
          <Link to="/stage" className="btn btn-ghost">
            去幻映秀场
          </Link>
        </div>
      </div>
    </div>
  );
}
