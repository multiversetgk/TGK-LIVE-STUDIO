import { PrismaClient } from '@prisma/client';
import { PrismaBetterSqlite3 } from '@prisma/adapter-better-sqlite3';

let adapterFactory: PrismaBetterSqlite3 | null = null;
let prisma: PrismaClient | null = null;

function getAdapterFactory() {
  if (!adapterFactory) {
    const databaseUrl = process.env.DATABASE_URL ?? 'file:./dev.db';
    adapterFactory = new PrismaBetterSqlite3({ url: databaseUrl });
  }
  return adapterFactory;
}

export function getPrismaClient(): PrismaClient {
  if (!prisma) {
    const factory = getAdapterFactory();
    prisma = new PrismaClient({ adapter: factory });
  }
  return prisma;
}

export async function disconnectPrisma(): Promise<void> {
  if (prisma) {
    await prisma.$disconnect();
    prisma = null;
  }
  adapterFactory = null;
}

export default getPrismaClient();
