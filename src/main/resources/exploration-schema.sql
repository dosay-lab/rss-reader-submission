-- D-051 candidate additions; not the formal physical schema.
CREATE TABLE genre (
 genre_id VARCHAR(64) PRIMARY KEY,
 name VARCHAR(100) NOT NULL,
 selectable BOOLEAN NOT NULL
);
CREATE TABLE article_genre (
 article_id BIGINT NOT NULL REFERENCES article(article_id),
 genre_id VARCHAR(64) NOT NULL REFERENCES genre(genre_id),
 classified_title VARCHAR(500) NOT NULL,
 classification_basis VARCHAR(64) NOT NULL,
 PRIMARY KEY (article_id,genre_id)
);
CREATE INDEX article_genre_by_genre ON article_genre(genre_id,article_id);
CREATE TABLE genre_relation (
 origin_genre_id VARCHAR(64) NOT NULL REFERENCES genre(genre_id),
 target_genre_id VARCHAR(64) NOT NULL REFERENCES genre(genre_id),
 PRIMARY KEY (origin_genre_id,target_genre_id),
 CHECK (origin_genre_id<>target_genre_id)
);
