-- Initialize databases for AutoTriage and Payment simulator in a single Postgres container
CREATE EXTENSION IF NOT EXISTS vector;

CREATE DATABASE payment;
GRANT ALL PRIVILEGES ON DATABASE payment TO autotriage;
CREATE USER payment WITH ENCRYPTED PASSWORD 'payment';
GRANT ALL PRIVILEGES ON DATABASE payment TO payment;

\c payment
CREATE EXTENSION IF NOT EXISTS vector;
GRANT ALL ON SCHEMA public TO payment;
GRANT ALL ON SCHEMA public TO autotriage;
