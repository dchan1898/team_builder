-- Fresh local schemas only: run 000 -> 001 -> 002 before ddl-auto=validate.
-- Baseline generated from d7ee7be JPA mappings using the MySQL dialect.
-- learning_observations.answer_id is intentionally added by migration 002.
-- Existing databases must not re-run this baseline or the later ALTER scripts.

create table chat_messages (created_at datetime(6), id bigint not null auto_increment, room_id bigint not null, sender_id bigint not null, client_message_id varchar(64) not null, content varchar(2000) not null, primary key (id)) engine=InnoDB;
create table chat_rooms (id bigint not null auto_increment, post_id bigint not null, requester_id bigint not null, updated_at datetime(6), primary key (id)) engine=InnoDB;
create table learning_observations (changed bit not null, current_observed_posterior float(53) not null, previous_observed_posterior float(53) not null, stage_order integer not null, id bigint not null auto_increment, observed_at datetime(6), user_id bigint not null, attempt_key varchar(255) not null, question_id varchar(255) not null, primary key (id)) engine=InnoDB;
create table post_tags (post_id bigint not null, tags varchar(255)) engine=InnoDB;
create table posts (capacity integer, date date, author_id bigint not null, end_at datetime(6), id bigint not null auto_increment, start_at datetime(6), title varchar(200) not null, goal varchar(500), contents varchar(10000) not null, location varchar(255), topic varchar(255), study_mode enum ('GENERAL','MENTOR_MENTEE'), primary key (id)) engine=InnoDB;
create table profile (id bigint not null auto_increment, user_id bigint, introduction varchar(1000), availability varchar(255), desired_role varchar(255), major varchar(255), name varchar(255), profile_visibility varchar(255), tech_stack varchar(255), university varchar(255), primary key (id)) engine=InnoDB;
create table study_applications (applicant_id bigint not null, created_at datetime(6), id bigint not null auto_increment, post_id bigint not null, updated_at datetime(6), status enum ('ACCEPTED','CANCELLED','PENDING','REJECTED'), primary key (id)) engine=InnoDB;
create table study_role_assignments (id bigint not null auto_increment, post_id bigint not null, user_id bigint not null, role enum ('MENTEE','MENTOR') not null, primary key (id)) engine=InnoDB;
create table user_stage_states (next_question_prior float(53) not null, observed_posterior float(53) not null, stage_order integer not null, answer_count bigint not null, change_count bigint not null, id bigint not null auto_increment, user_id bigint not null, parameter_version varchar(255) not null, primary key (id)) engine=InnoDB;
create table users (id bigint not null auto_increment, email varchar(255) not null, password varchar(255) not null, primary key (id)) engine=InnoDB;
create index IDX7crff2qmtc0ysspgh0lwccl5g on chat_messages (room_id, id);
alter table chat_messages add constraint UKi9md3m7l66xo88yjtba6mi4d8 unique (room_id, sender_id, client_message_id);
alter table chat_rooms add constraint UKkqhm2e88qw82s738stvoty9h unique (post_id, requester_id);
alter table learning_observations add constraint UKb13fcjv942r6x6mw156k76dh unique (user_id, attempt_key, question_id);
alter table profile add constraint UKc1dkiawnlj6uoe6fnlwd6j83j unique (user_id);
alter table study_applications add constraint UKdjgh3i78mk0fon752p2l5b4el unique (post_id, applicant_id);
alter table study_role_assignments add constraint UKcocb2s5onhyl50kp95iiyg0bv unique (post_id, user_id);
alter table user_stage_states add constraint UK9rj8x785hqj3r69tgopqjg7v9 unique (user_id, stage_order);
alter table users add constraint UK6dotkott2kjsp8vw4d0m25fb7 unique (email);
alter table chat_messages add constraint FKhalwepod3944695ji0suwoqb9 foreign key (room_id) references chat_rooms (id);
alter table chat_messages add constraint FKgiqeap8ays4lf684x7m0r2729 foreign key (sender_id) references users (id);
alter table chat_rooms add constraint FK5a17nbflkx8cdvinwg1ipgxfx foreign key (post_id) references posts (id);
alter table chat_rooms add constraint FKe8fixrm4tdbymwxgx4vmmlmhb foreign key (requester_id) references users (id);
alter table learning_observations add constraint FKcm8h8t2wav7lwvl3rswcuxtf9 foreign key (user_id) references users (id);
alter table post_tags add constraint FKkifam22p4s1nm3bkmp1igcn5w foreign key (post_id) references posts (id);
alter table posts add constraint FK6xvn0811tkyo3nfjk2xvqx6ns foreign key (author_id) references users (id);
alter table profile add constraint FKs14jvsf9tqrcnly0afsv0ngwv foreign key (user_id) references users (id);
alter table study_applications add constraint FK4pia3jwt847kpi8qp8vfrysmk foreign key (applicant_id) references users (id);
alter table study_applications add constraint FKbdexdb8morf986juski8b0w4n foreign key (post_id) references posts (id);
alter table study_role_assignments add constraint FKnyuakg6r91j899xmylipv1pn0 foreign key (post_id) references posts (id);
alter table study_role_assignments add constraint FKgdg6dxaji2sfaqrowaaro0dfg foreign key (user_id) references users (id);
alter table user_stage_states add constraint FKnog6cdxuhowig8x5471xb6j9t foreign key (user_id) references users (id);
