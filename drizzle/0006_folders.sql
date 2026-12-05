CREATE TABLE `dirs` (
	`id` text PRIMARY KEY NOT NULL,
	`parent_id` text,
	`collection_id` text,
	`name` text NOT NULL,
	`color` text,
	`icon` text,
	`sort` integer DEFAULT 0 NOT NULL,
	`pinned` integer DEFAULT false NOT NULL,
	`created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
	`updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
	FOREIGN KEY (`parent_id`) REFERENCES `dirs`(`id`) ON UPDATE no action ON DELETE cascade,
	FOREIGN KEY (`collection_id`) REFERENCES `folders`(`id`) ON UPDATE no action ON DELETE set null
);
--> statement-breakpoint
CREATE INDEX `dirs_parent_idx` ON `dirs` (`parent_id`);--> statement-breakpoint
CREATE INDEX `dirs_collection_idx` ON `dirs` (`collection_id`);--> statement-breakpoint
ALTER TABLE `bookmarks` ADD `dir_id` text REFERENCES dirs(id) ON DELETE set null;--> statement-breakpoint
CREATE INDEX `bookmarks_dir_idx` ON `bookmarks` (`dir_id`);