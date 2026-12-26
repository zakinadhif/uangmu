import fs from "node:fs";
import path from "node:path";
import { DatabaseSync } from "node:sqlite";
import { fileURLToPath } from "node:url";

const migrationsDir = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  "../migrations"
);

export interface MockD1WithStats {
  db: D1Database;
  sqlite: DatabaseSync;
  applyAllMigrations: () => void;
}

export function createInMemoryD1(): MockD1WithStats {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec("PRAGMA foreign_keys = ON;");

  function createPreparedStatement(sql: string, boundValues: unknown[] = []) {
    return {
      bind(...values: unknown[]) {
        return createPreparedStatement(sql, values);
      },
      async first<T = Record<string, unknown>>(colName?: string): Promise<T | null> {
        const stmt = sqlite.prepare(sql);
        const row = stmt.get(...(boundValues as any[])) as
          | Record<string, unknown>
          | undefined;
        if (!row) return null;
        if (colName) return (row[colName] as T) ?? null;
        return row as T;
      },
      async all<T = Record<string, unknown>>() {
        const stmt = sqlite.prepare(sql);
        const rows = stmt.all(...(boundValues as any[])) as T[];
        return {
          results: rows,
          success: true,
          meta: { changes: 0, last_row_id: 0 },
        };
      },
      async run() {
        const stmt = sqlite.prepare(sql);
        const res = stmt.run(...(boundValues as any[]));
        return {
          results: [],
          success: true,
          meta: {
            changes: Number(res.changes),
            last_row_id: res.lastInsertRowid,
          },
        };
      },
      async raw<T = unknown[]>(): Promise<T[]> {
        const stmt = sqlite.prepare(sql);
        const rows = stmt.all(...(boundValues as any[])) as Record<
          string,
          unknown
        >[];
        return rows.map((r) => Object.values(r) as unknown as T);
      },
    };
  }

  const db = {
    prepare(sql: string) {
      return createPreparedStatement(sql);
    },
    async exec(sql: string) {
      sqlite.exec(sql);
      return { count: 1, duration: 0 };
    },
    async batch(statements: Array<{ run: () => Promise<unknown> }>) {
      const results = [];
      for (const stmt of statements) {
        results.push(await stmt.run());
      }
      return results;
    },
    async dump() {
      return new ArrayBuffer(0);
    },
    withSession() {
      return this;
    },
  } as unknown as D1Database;

  function applyAllMigrations() {
    const files = fs
      .readdirSync(migrationsDir)
      .filter((f) => f.endsWith(".sql"))
      .sort();
    for (const file of files) {
      const sql = fs.readFileSync(path.join(migrationsDir, file), "utf8");
      sqlite.exec(sql);
    }
  }

  return { db, sqlite, applyAllMigrations };
}
