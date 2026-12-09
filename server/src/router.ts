/** Pico router: method + path pattern matching, `:param` extraction. */
import { readJson } from "./util/http.ts";

export type Ctx = {
  req: Request;
  url: URL;
  params: Record<string, string>;
  body: any;
};

export type Handler = (ctx: Ctx) => Response | Promise<Response>;

type Route = { method: string; parts: string[]; handler: Handler };

export class Router {
  private routes: Route[] = [];

  private add(method: string, path: string, handler: Handler): this {
    this.routes.push({
      method,
      parts: path.split("/").filter(Boolean),
      handler,
    });
    return this;
  }

  get(path: string, h: Handler) { return this.add("GET", path, h); }
  post(path: string, h: Handler) { return this.add("POST", path, h); }
  put(path: string, h: Handler) { return this.add("PUT", path, h); }
  patch(path: string, h: Handler) { return this.add("PATCH", path, h); }
  delete(path: string, h: Handler) { return this.add("DELETE", path, h); }

  /** Returns null when nothing matched so the caller can fall through to static files. */
  async handle(req: Request, url: URL): Promise<Response | null> {
    const segments = url.pathname.split("/").filter(Boolean);

    for (const route of this.routes) {
      if (route.method !== req.method) continue;
      if (route.parts.length !== segments.length) continue;

      const params: Record<string, string> = {};
      let matched = true;
      for (let i = 0; i < route.parts.length; i++) {
        const part = route.parts[i];
        const value = segments[i];
        if (part.startsWith(":")) {
          params[part.slice(1)] = decodeURIComponent(value);
        } else if (part !== value) {
          matched = false;
          break;
        }
      }
      if (!matched) continue;

      const contentType = req.headers.get("content-type") ?? "";
      const body = contentType.includes("application/json") ? await readJson(req) : {};
      return route.handler({ req, url, params, body });
    }
    return null;
  }
}
