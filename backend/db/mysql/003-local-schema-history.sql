-- Local Docker initialization marker. Executed only on a new, empty volume.
CREATE TABLE capstone_schema_migrations (
    version VARCHAR(80) NOT NULL PRIMARY KEY,
    content_sha256 CHAR(64) NOT NULL,
    applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;
INSERT INTO capstone_schema_migrations (version, content_sha256) VALUES
('000-baseline.sql', 'bdfe8da1314b513d14849c5159a237e74080904fa677e7ed594d0eb17c0d2254'),
('001-learning-diagnosis.sql', '13738b1e9e7838f10b91cceead1fca368b77b8419eb9fd645181870a9de4d458'),
('002-ai-diagnosis-integration.sql', '5c6a8a47356856ef8df0ad03fd7cd2c265c35989f3d016bbe5cbffd8dc96a201');
