create table tome_meta(schema_version int primary key,world_uuid uuid not null);
create table books(
 book_id uuid primary key, carrier_type text not null default 'item_book',owner_id uuid,
 creation_operation_id uuid unique not null,title text not null,author_name text,state text not null,
 created_by_type text default 'player',created_by_id uuid,editor_type text default 'player',editor_id uuid,
 signed_by_type text,signed_by_id uuid,signed_at timestamptz,
 copied_from_book_id uuid,copied_from_version bigint,
 part_count int,chapter_count int,section_count int,total_chars int,version bigint not null,
 created_at timestamptz default now(),updated_at timestamptz default now());
create table book_parts(part_id uuid primary key,book_id uuid references books not null,seq int not null,title text not null,
 unique(book_id,seq),unique(book_id,part_id));
create table book_chapters(chapter_id uuid primary key,book_id uuid not null,part_id uuid not null,seq int not null,title text not null,summary text not null,
 foreign key(book_id,part_id) references book_parts(book_id,part_id) on delete cascade,
 unique(part_id,seq),unique(book_id,chapter_id));
create table book_sections(section_id uuid primary key,book_id uuid not null,chapter_id uuid not null,seq int not null,title text not null,summary text not null,content text not null,updated_at timestamptz default now(),
 foreign key(book_id,chapter_id) references book_chapters(book_id,chapter_id) on delete cascade,unique(chapter_id,seq));
create table operation_receipts(operation_id uuid primary key,actor uuid not null,book_id uuid references books not null,resulting_version bigint not null,outcome text not null,created_at timestamptz default now());
