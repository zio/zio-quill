CREATE TABLE Person(
    name VARCHAR(255),
    age int
);

CREATE TABLE Couple(
    her VARCHAR(255),
    him VARCHAR(255)
);

CREATE TABLE Department(
    dpt VARCHAR(255)
);

CREATE TABLE Employee(
    emp VARCHAR(255),
    dpt VARCHAR(255),
    salary int
);

CREATE TABLE Task(
    emp VARCHAR(255),
    tsk VARCHAR(255)
);

CREATE TABLE JsonbEntity(
     name VARCHAR(255),
     value JSONB
);

CREATE TABLE JsonEntity(
    name VARCHAR(255),
    value JSON
);

CREATE TABLE TimeEntity(
    sqlDate        DATE,                     -- java.sql.Date
    sqlTime        TIME,                     -- java.sql.Time
    sqlTimestamp   TIMESTAMP,                -- java.sql.Timestamp
    timeLocalDate      DATE,                     -- java.time.LocalDate
    timeLocalTime      TIME,                     -- java.time.LocalTime
    timeLocalDateTime  TIMESTAMP,                -- java.time.LocalDateTime
    timeZonedDateTime  TIMESTAMP WITH TIME ZONE, -- java.time.ZonedDateTime
    timeInstant        TIMESTAMP WITH TIME ZONE, -- java.time.Instant
    -- Postgres actually has a notion of a Time+Timezone type unlike most DBs
    timeOffsetTime     TIME WITH TIME ZONE,      -- java.time.OffsetTime
    timeOffsetDateTime TIMESTAMP WITH TIME ZONE  -- java.time.OffsetDateTime
);

CREATE TABLE EncodingTestEntity(
    v1 VARCHAR(255),
    v2 DECIMAL(5,2),
    v3 BOOLEAN,
    v4 SMALLINT,
    v5 SMALLINT,
    v6 INTEGER,
    v7 BIGINT,
    v8 FLOAT,
    v9 DOUBLE PRECISION,
    v10 BYTEA,
    v11 TIMESTAMP,
    v12 VARCHAR(255),
    v13 DATE,
    v14 UUID,
    o1 VARCHAR(255),
    o2 DECIMAL(5,2),
    o3 BOOLEAN,
    o4 SMALLINT,
    o5 SMALLINT,
    o6 INTEGER,
    o7 BIGINT,
    o8 FLOAT,
    o9 DOUBLE PRECISION,
    o10 BYTEA,
    o11 TIMESTAMP,
    o12 VARCHAR(255),
    o13 DATE,
    o14 UUID,
    o15 TEXT
);

CREATE TABLE EncodingUUIDTestEntity(
    v1 UUID
);

CREATE TABLE TestEntity(
    s VARCHAR(255),
    i INTEGER primary key,
    l BIGINT,
    o INTEGER,
    b BOOLEAN
);

CREATE TABLE TestEntity2(
    s VARCHAR(255),
    i INTEGER,
    l BIGINT
);

CREATE TABLE TestEntity3(
    s VARCHAR(255),
    i INTEGER,
    l BIGINT
);

CREATE TABLE TestEntity4(
    i SERIAL PRIMARY KEY
);

CREATE TABLE TestEntity5(
    i SERIAL PRIMARY KEY,
    s VARCHAR(255)
);

CREATE TABLE Product(
    description VARCHAR(255),
    id SERIAL PRIMARY KEY,
    sku BIGINT
);

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE Barcode(
    uuid UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    description TEXT
);

CREATE TABLE DateEncodingTestEntity (
    v1 DATE,
    v2 TIMESTAMP,
    v3 TIMESTAMP WITH TIME ZONE
);

CREATE TABLE ArraysTestEntity (
    texts TEXT[],
    decimals DECIMAL(5,2)[],
    bools BOOLEAN[],
    bytes SMALLINT[],
    shorts SMALLINT[],
    ints INTEGER[],
    longs BIGINT[],
    floats FLOAT[],
    doubles DOUBLE PRECISION[],
    timestamps TIMESTAMP[],
    dates DATE[],
    uuids UUID[]
);

CREATE TABLE ArrayOps (
  id int,
  numbers int[]
);

CREATE TABLE Contact(
    firstName VARCHAR(255),
    lastName VARCHAR(255),
    age int,
    addressFk int,
    extraInfo VARCHAR(255)
);

CREATE TABLE Address(
    id int,
    street VARCHAR(255),
    zip int,
    otherExtraInfo VARCHAR(255)
);


CREATE TABLE Contact_Snake(
    first_name VARCHAR(255),
    last_name VARCHAR(255),
    age int,
    address_fk int,
    extra_info VARCHAR(255)
);

-- For testing ColumnsFlicer query plan generation
-- (i.e. queries where physical absence of a column should generate a different query plan)
create table PersonT(id serial primary key, first varchar(255), last varchar(255), age int);
create table AddressT(ownerId int unique, street varchar(255), CONSTRAINT fk_person FOREIGN KEY(ownerId) REFERENCES PersonT(id));
