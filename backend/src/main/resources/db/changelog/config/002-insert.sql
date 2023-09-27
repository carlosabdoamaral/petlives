-- COUNTRY
INSERT INTO country_tb(name, code) VALUES('BRAZIL', 'BR');
INSERT INTO country_tb(name, code) VALUES('UNITED STATES', 'USA');
INSERT INTO country_tb(name, code) VALUES('ARGENTINA', 'ARG');


-- STORE - Must be removed
INSERT INTO store_item_tb(name, price, discount, quantity) VALUES ('Coleira para gato', 49.99, 5.0, 100);
INSERT INTO store_item_tb(name, price, discount, quantity) VALUES ('Ração pedigree 15kg', 150, 0.0, 5);

-- ACCOUNT - Must be removed
INSERT INTO account_tb(id_country, name, phone, email, password, birthdate)
VALUES (
    (SELECT id FROM country_tb where code = 'BR'),
    'Carlos Alberto Barcelos do Amaral',
    '48 99999-9999',
    'carlosabdoamaral@gmail.com',
    'mudar',
    '03-06-2004'
);


-- PET
INSERT INTO pet_tb(id_owner, name, birthdate)
VALUES (
    (SELECT id FROM account_tb WHERE email = 'carlosabdoamaral@gmail.com'),
    'Delegado',
    '09-08-2018'
);
INSERT INTO pet_adoption_tb(name, description, size, characteristics, color, type)
VALUES ('Tob', 'Tob é um pet muito familia e bla bla bla', 'M', 'ARTEIRO,FAMILIA,DIVERTIDO', 'Branco e preto', 'DOG');


-- POST
INSERT INTO post_tb(id_author, title, description) VALUES (
    (SELECT id FROM account_tb WHERE email = 'carlosabdoamaral@gmail.com'),
    'Post teste',
   'bla bla bla'
);