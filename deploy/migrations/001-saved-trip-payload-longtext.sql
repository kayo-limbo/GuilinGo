-- MySQL 8. Run once against an existing GuilinGo database before the new backend starts.
ALTER TABLE saved_trips MODIFY COLUMN payload LONGTEXT NOT NULL;
