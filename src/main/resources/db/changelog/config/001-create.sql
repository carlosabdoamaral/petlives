CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- CREATE TYPE theme_enum AS ENUM ('SYSTEM', 'LIGHT', 'DARK');
-- CREATE TYPE reaction_enum AS ENUM ('LIKE', 'LOVE', 'FUNNY', 'IMPORTANT');
-- CREATE TYPE pet_size_enum AS ENUM ('S', 'M', 'L', 'XL');
-- CREATE TYPE pet_type_enum AS ENUM ('DOG', 'CAT', 'OTHER');
-- CREATE TYPE status_enum AS ENUM (
--     'CANCELED', 'NOT_STARTED', 'IN PROGRESS', 'DONE',
--     'PENDING', 'PROCESSING', 'PROCESSED',
--     'SUCCESS', 'ERROR'
--     );

CREATE TABLE store_item_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name       VARCHAR(255) NOT NULL,
    price      DOUBLE PRECISION DEFAULT 0.0,
    discount   DOUBLE PRECISION DEFAULT 0.0,
    quantity   INT          NOT NULL,
    created_at TIMESTAMP        DEFAULT now(),
    updated_at TIMESTAMP        DEFAULT now()
);

CREATE TABLE country_tb
(
    id   UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name VARCHAR(50),
    code VARCHAR(6)
);

CREATE TABLE account_settings_tb
(
    id                       UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_account               UUID,
    theme                    VARCHAR(50)       DEFAULT 'SYSTEM',
    send_email_notifications BOOLEAN          DEFAULT FALSE,
    created_at               TIMESTAMP        DEFAULT now()
);

CREATE TABLE account_tb
(
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_country      UUID REFERENCES country_tb (id),
    id_settings     UUID REFERENCES account_settings_tb (id),
    name            VARCHAR(255) NOT NULL,
    phone           VARCHAR(50)      DEFAULT '',
    email           VARCHAR(255) NOT NULL,
    password        VARCHAR(255) NOT NULL,
    birthdate       DATE         NOT NULL,
    prev_password   VARCHAR(255)     DEFAULT '',
    two_factor_code VARCHAR(6)       DEFAULT '',
    created_at      TIMESTAMP        DEFAULT now()
);

CREATE TABLE pet_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_owner   UUID REFERENCES account_tb (id) NOT NULL,
    name       VARCHAR(50)                     NOT NULL,
    birthdate  DATE             DEFAULT NULL,
    created_at TIMESTAMP        DEFAULT now()
);

CREATE TABLE pet_adoption_tb
(
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(50)   NOT NULL,
    description     VARCHAR(255)  NOT NULL,
    size            VARCHAR(50) NOT NULL,
    characteristics VARCHAR(255),
    color           VARCHAR(50),
    type            VARCHAR(50) NOT NULL,
    created_at      TIMESTAMP        DEFAULT now()
);

CREATE TABLE pet_adoption_request_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_account UUID REFERENCES account_tb (id),
    id_pet     UUID REFERENCES pet_adoption_tb (id),
    status     VARCHAR(50)      DEFAULT 'NOT_STARTED',
    created_at TIMESTAMP        DEFAULT now()
);

CREATE TABLE post_tb
(
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_author   UUID REFERENCES account_tb (id) NOT NULL,
    title       VARCHAR(50)                     NOT NULL,
    description VARCHAR(255)                    NOT NULL,
    is_blocked  BOOLEAN          DEFAULT FALSE,
    is_hidden   BOOLEAN          DEFAULT FALSE,
    deleted_at  TIMESTAMP        DEFAULT NULL,
    created_at  TIMESTAMP        DEFAULT now()
);

CREATE TABLE post_reactions_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_post    UUID REFERENCES post_tb (id)    NOT NULL,
    content    VARCHAR(50)                   NOT NULL,
    deleted_at TIMESTAMP        DEFAULT NULL,
    created_at TIMESTAMP        DEFAULT now(), -- Conta que está reagindo
    id_account UUID REFERENCES account_tb (id) NOT NULL
);

CREATE TABLE post_comments_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_post    UUID REFERENCES post_tb (id)    NOT NULL,
    content    VARCHAR(255)                    NOT NULL,
    deleted_at TIMESTAMP        DEFAULT NULL,
    created_at TIMESTAMP        DEFAULT now(), -- Conta que está comentando
    id_account UUID REFERENCES account_tb (id) NOT NULL
);

CREATE TABLE store_transaction_tb
(
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    id_account UUID references account_tb (id)    not null,
    id_item    UUID REFERENCES store_item_tb (id) not null,
    status     VARCHAR(50)      default 'PENDING',
    created_at TIMESTAMP        DEFAULT now()
);