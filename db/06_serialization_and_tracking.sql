SET search_path TO pharma_manufacturing;

-- 1. Create Product_Serialization
CREATE TABLE Product_Serialization (
    Serial_No  VARCHAR(36) PRIMARY KEY, -- e.g. UUID
    Batch_No   NUMERIC(10) NOT NULL REFERENCES Batch(Batch_No) ON DELETE RESTRICT ON UPDATE CASCADE,
    Status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (Status IN ('ACTIVE', 'RECALLED', 'CONSUMED')),
    Created_At TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Pin search_path on every function/procedure so triggers work when the Spring Boot app calls them (fixes: relation "batch" does not exist)
DO $$ DECLARE r RECORD; BEGIN FOR r IN SELECT p.oid::regprocedure AS signature, p.prokind FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname = 'pharma_manufacturing' AND p.prokind IN ('f', 'p') LOOP EXECUTE format('ALTER %s %s SET search_path = pharma_manufacturing, public', CASE r.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END, r.signature); END LOOP; END $$;
