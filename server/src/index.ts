import Fastify from "fastify";
import cors from "@fastify/cors";
import rateLimit from "@fastify/rate-limit";
import { env } from "./env.ts";
import { pool, pingDatabase } from "./db.ts";
import { registerRoutes } from "./routes.ts";
import { syncAllConnections } from "./sync.ts";
import { HttpError, zodMessage } from "./http.ts";
import { ZodError } from "zod";

async function main(): Promise<void> {
  // Fail closed on insecure defaults rather than running production with placeholder secrets.
  if (env.isProduction) {
    if (env.jwtSecret.includes("development-only")) {
      throw new Error("JWT_SECRET must be set in production.");
    }
    if (!env.tokenEncryptionKey || env.tokenEncryptionKey.length < 32) {
      throw new Error("TOKEN_ENCRYPTION_KEY (32+ characters) must be set in production.");
    }
    if (!env.publicBaseUrl.startsWith("https://")) {
      console.warn("[warn] PUBLIC_BASE_URL is not https — OAuth providers will reject the redirect URI.");
    }
  }

  const app = Fastify({
    logger: {
      level: env.isProduction ? "info" : "debug",
      redact: {
        paths: [
          "req.headers.authorization",
          "req.headers.cookie",
          "req.body.password",
          "req.body.refreshToken",
          "req.body.imageBase64",
        ],
        censor: "[redacted]",
      },
    },
    bodyLimit: 6 * 1024 * 1024,
    trustProxy: true,
  });

  await app.register(cors, { origin: true, credentials: false, maxAge: 86_400 });
  await app.register(rateLimit, { max: 300, timeWindow: "1 minute", allowList: [] });

  app.setErrorHandler((error, request, reply) => {
    if (error instanceof HttpError) {
      return reply.code(error.status).send(error.toBody());
    }
    if (error instanceof ZodError) {
      return reply.code(400).send({ error: "validation_error", message: zodMessage(error), requiredEnv: [], setupDocsUrl: "" });
    }
    const status = (error as { statusCode?: number }).statusCode ?? 500;
    if (status >= 500) request.log.error({ err: error }, "unhandled error");
    return reply.code(status).send({
      error: status === 429 ? "rate_limited" : "internal_error",
      message:
        status >= 500
          ? "Something went wrong on the Pulseboard server. Check the server logs for this request id."
          : error.message,
      requiredEnv: [],
      setupDocsUrl: "",
    });
  });

  app.setNotFoundHandler((_request, reply) => {
    reply.code(404).send({ error: "not_found", message: "Unknown endpoint.", requiredEnv: [], setupDocsUrl: "" });
  });

  await registerRoutes(app);

  const connected = await pingDatabase();
  if (!connected) {
    console.warn(
      "[db] Could not reach Postgres. Set DATABASE_URL and run `npm run migrate`. The API is still serving /health.",
    );
  }

  await app.listen({ port: env.port, host: env.host });
  app.log.info(
    `Pulseboard API listening on ${env.host}:${env.port} (public URL: ${env.publicBaseUrl})`,
  );

  // Background sync every 15 minutes while the process is up. Serverless deployments should call
  // POST /v1/sync from a scheduler instead; both paths use the same engine.
  const intervalMs = 15 * 60_000;
  const timer = setInterval(() => {
    syncAllConnections().catch((error) => app.log.error({ err: error }, "scheduled sync failed"));
  }, intervalMs);
  timer.unref();

  const shutdown = async (signal: string) => {
    app.log.info(`received ${signal}, shutting down`);
    clearInterval(timer);
    await app.close();
    await pool.end().catch(() => undefined);
    process.exit(0);
  };
  process.on("SIGTERM", () => void shutdown("SIGTERM"));
  process.on("SIGINT", () => void shutdown("SIGINT"));
}

main().catch((error) => {
  console.error("[fatal] API failed to start:", error);
  process.exit(1);
});
