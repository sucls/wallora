import type { ReactNode } from 'react';

interface Props {
  title: string;
  titleId?: string;
  description?: ReactNode;
  extra?: ReactNode;
}

/** Ant Design Pro 风格页头：标题 + 说明 + 右侧操作区。 */
export default function PageHeader({ title, titleId, description, extra }: Props) {
  return (
    <div className="page-head">
      <div className="page-head-main">
        <h1 className="page-title" id={titleId}>
          {title}
        </h1>
        {description ? <p className="page-subtitle">{description}</p> : null}
      </div>
      {extra ? <div className="page-extra">{extra}</div> : null}
    </div>
  );
}
