import { PrismaClient } from '@prisma/client';
import { PrismaSqlite } from 'prisma-adapter-sqlite';

let adapterFactory: ReturnType<typeof PrismaSqlite> | null = null;
let prisma: PrismaClient | null = null;

function getAdapterFactory() {
  if (!adapterFactory) {
    const databaseUrl = process.env.DATABASE_URL ?? 'file:./dev.db';
    adapterFactory = new PrismaSqlite({ url: databaseUrl }, {});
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
