CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(50)  NOT NULL,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('REVIEWER', 'DEVELOPER', 'APPROVER'))
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE documents (
    id      BIGINT       NOT NULL AUTO_INCREMENT,
    name    VARCHAR(100) NOT NULL,
    edition VARCHAR(20)  NOT NULL COMMENT '設計書の版',
    PRIMARY KEY (id),
    CONSTRAINT uk_documents_name_edition UNIQUE (name, edition)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE findings (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    document_id BIGINT        NOT NULL,
    location    VARCHAR(100)  NOT NULL COMMENT '該当箇所',
    content     VARCHAR(2000) NOT NULL,
    severity    VARCHAR(10)   NOT NULL,
    status      VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    reporter_id BIGINT        NOT NULL COMMENT '指摘した人',
    assignee_id BIGINT        NOT NULL COMMENT '担当に選ばれた人',
    due_date    DATE          NOT NULL,
    resolution  VARCHAR(1000) NULL COMMENT '最新の対応内容',
    version     INT           NOT NULL DEFAULT 0 COMMENT '楽観的ロック用の更新番号',
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_findings_document FOREIGN KEY (document_id) REFERENCES documents (id),
    CONSTRAINT fk_findings_reporter FOREIGN KEY (reporter_id) REFERENCES users (id),
    CONSTRAINT fk_findings_assignee FOREIGN KEY (assignee_id) REFERENCES users (id),
    CONSTRAINT ck_findings_severity CHECK (severity IN ('HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_findings_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')),
    INDEX ix_findings_status_due (status, due_date)
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE finding_histories (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    finding_id  BIGINT        NOT NULL,
    from_status VARCHAR(20)   NULL COMMENT '登録時はNULL',
    to_status   VARCHAR(20)   NOT NULL,
    comment     VARCHAR(1000) NULL COMMENT '対応内容または差し戻しの理由',
    operator_id BIGINT        NOT NULL,
    operated_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_histories_finding FOREIGN KEY (finding_id) REFERENCES findings (id),
    CONSTRAINT fk_histories_operator FOREIGN KEY (operator_id) REFERENCES users (id),
    CONSTRAINT ck_histories_from CHECK (from_status IN ('OPEN', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')),
    CONSTRAINT ck_histories_to CHECK (to_status IN ('OPEN', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'))
) DEFAULT CHARSET = utf8mb4;
