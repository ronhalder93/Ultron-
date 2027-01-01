const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const htmlPath = path.join(__dirname, "..", "app", "src", "main", "assets", "index.html");
const html = fs.readFileSync(htmlPath, "utf8");
const script = html.match(/<script>([\s\S]*?)<\/script>/)?.[1];
assert.ok(script, "Agnes HTML must contain its application script");

function sourceBetween(start, end) {
  const startIndex = script.indexOf(start);
  const endIndex = script.indexOf(end, startIndex);
  assert.ok(startIndex >= 0 && endIndex > startIndex, `Missing ${start}`);
  return script.slice(startIndex, endIndex);
}

test("legacy saved Agnes models migrate without losing account data", () => {
  const stored = {
    apiKey: "test-key",
    providers: [{
      id: "agnes",
      models: {
        chat: ["agnes-2.5-flash", "agnes-2.0-flash"],
        image: ["agnes-image-2.1-flash"],
        video: ["agnes-video-v2.0"],
      },
    }],
    sel: {
      chat: "agnes-1.5-flash",
      image: "agnes-image-2.0-flash",
      video: "agnes-video-v2.0",
    },
    chats: [{ id: "saved-chat" }],
    chars: [{ id: "saved-character" }],
  };
  const context = {
    structuredClone,
    localStorage: { getItem: () => JSON.stringify(stored) },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("const DEFAULTS =", "function save()")}\nthis.run = load;`,
    context,
  );

  const migrated = context.run();
  assert.equal(migrated.apiKey, "test-key");
  assert.deepEqual(Array.from(migrated.providers[0].models.chat), ["agnes-3.0-flash"]);
  assert.deepEqual(Array.from(migrated.providers[0].models.image), ["agnes-image-2.5-flash"]);
  assert.deepEqual(Array.from(migrated.providers[0].models.video), ["agnes-video-2.5"]);
  assert.equal(migrated.sel.chat, "agnes-3.0-flash");
  assert.equal(migrated.sel.image, "agnes-image-2.5-flash");
  assert.equal(migrated.sel.video, "agnes-video-2.5");
  assert.equal(migrated.chats[0].id, "saved-chat");
  assert.equal(migrated.chars[0].id, "saved-character");
});

test("character-reference image generation uses Agnes Image 2.5 request format", async () => {
  const requests = [];
  const provider = {
    apiKey: "test-key",
    models: { nsfwImage: [] },
  };
  const context = {
    S: { gen: { size: "1024x1024" }, unc: 0, nude: 0 },
    prov: () => provider,
    modelFor: (key) => ({
      image: "agnes-image-2.5-flash",
      nsfwImage: "agnes-image-2.5-flash",
    })[key],
    H: () => ({ Authorization: "Bearer test-key", "Content-Type": "application/json" }),
    U: (_p, route) => `https://api.example/v1${route}`,
    fetch: async (url, options) => {
      requests.push({ url, body: JSON.parse(options.body) });
      return {
        ok: true,
        json: async () => ({ data: [{ url: "https://api.example/character.png" }] }),
      };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function apiFailure(", "async function streamChat")}\n` +
      `${sourceBetween("function imageRatio(", "function deepFind")}\nthis.run = genImage;`,
    context,
  );

  const refs = ["data:image/jpeg;base64,AA==", "data:image/png;base64,AQ=="];
  const result = await context.run("character portrait", { refs, size: "768x1024" });

  assert.equal(result, "https://api.example/character.png");
  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, "https://api.example/v1/images/generations");
  assert.deepEqual(requests[0].body, {
    model: "agnes-image-2.5-flash",
    prompt: "character portrait",
    size: "1K",
    ratio: "3:4",
    extra_body: { response_format: "url", image: refs },
  });
});

test("reference rejection never retries without the reference images", async () => {
  const requests = [];
  const context = {
    S: { gen: { size: "1024x1024" }, unc: 0, nude: 0 },
    prov: () => ({ apiKey: "test-key", models: { nsfwImage: [] } }),
    modelFor: () => "agnes-image-2.5-flash",
    H: () => ({}),
    U: () => "https://api.example/v1/images/generations",
    fetch: async (_url, options) => {
      requests.push(JSON.parse(options.body));
      return { ok: false, status: 400, text: async () => "unsupported reference" };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function apiFailure(", "async function streamChat")}\n` +
      `${sourceBetween("function imageRatio(", "function deepFind")}\nthis.run = genImage;`,
    context,
  );

  await assert.rejects(
    context.run("character portrait", { refs: ["data:image/jpeg;base64,AA=="] }),
    /Image generation HTTP 400/,
  );
  assert.equal(requests.length, 1);
  assert.deepEqual(requests[0].extra_body.image, ["data:image/jpeg;base64,AA=="]);
});

test("image mode reaches the Agnes generator with the configured size", async () => {
  let imageCall;
  const state = {
    gen: { size: "1024x1024" },
    nude: 0,
    chats: [],
    chars: [],
  };
  const chat = { id: "chat-1", messages: [] };
  const context = {
    S: state,
    charOf: () => null,
    isNude: () => false,
    buildImgPrompt: (prompt) => prompt,
    genImage: async (prompt, options) => {
      imageCall = { prompt, options };
      return "https://api.example/generated.png";
    },
    drawChat: () => {},
    setStatus: () => {},
    save: () => {},
    drawGrid: () => {},
    quickCaption: async () => "",
    setSend: () => {},
    toast: () => {},
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function imgSize(", "async function readImgJson")}\n` +
      `${sourceBetween("async function mediaRun(", "function regen(")}\nthis.run = mediaRun;`,
    context,
  );

  await context.run(chat, "Selfie do", "image");

  assert.equal(imageCall.prompt, "Selfie do");
  assert.equal(imageCall.options.size, "1024x1024");
  assert.equal(chat.messages[0].kind, "image");
  assert.equal(chat.messages[0].media, "https://api.example/generated.png");
});

test("chat sends the verified Agnes 3.0 model and stops on quota errors", async () => {
  const requestedModels = [];
  const context = {
    S: {
      sel: { chat: "agnes-3.0-flash" },
      unc: 0,
      gen: { temp: 0.7, max: 2048, codeMax: 4096 },
    },
    AbortController,
    TextDecoder,
    prov: () => ({
      apiKey: "test-key",
      models: { chat: ["agnes-3.0-flash"] },
    }),
    U: () => "https://api.example/v1/chat/completions",
    H: () => ({ Authorization: "Bearer test-key" }),
    save: () => {},
    toast: () => {},
    fetch: async (_url, options) => {
      requestedModels.push(JSON.parse(options.body).model);
      return {
        ok: false,
        status: 429,
        text: async () => JSON.stringify({ error: { message: "free user API rate limit" } }),
      };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function apiFailure(", "async function streamChat")}\n` +
      `${sourceBetween("function modelCandidates(", "/* ============ image gen ============")}\n` +
      "this.run = streamChat;",
    context,
  );

  await assert.rejects(
    context.run([], "chat", () => {}),
    /rate limit reached \(HTTP 429\).*free user API rate limit/,
  );
  assert.deepEqual(requestedModels, ["agnes-3.0-flash"]);
});

test("video uses Agnes Video 2.5 creation and polling formats", async () => {
  const requests = [];
  const context = {
    S: { gen: { vidSize: "768x1152", frames: 121, fps: 24 } },
    prov: () => ({
      apiKey: "test-key",
      baseUrl: "https://api.example/v1",
      videoBase: "https://api.example",
    }),
    modelFor: () => "agnes-video-2.5",
    U: (_p, route) => `https://api.example/v1${route}`,
    H: () => ({ Authorization: "Bearer test-key" }),
    setStatus: () => {},
    setTimeout: (callback) => callback(),
    fetch: async (url, options) => {
      requests.push({ url, options, body: options.body && JSON.parse(options.body) });
      if (options.method === "POST") {
        return { ok: true, json: async () => ({ video_id: "video-123" }) };
      }
      return {
        ok: true,
        text: async () => JSON.stringify({ status: "completed", video_url: "https://cdn.example/result.mp4" }),
      };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function apiFailure(", "async function streamChat")}\n` +
      `${sourceBetween("function deepFind(", "function setStatus(")}\nthis.run = genVideo;`,
    context,
  );

  const result = await context.run("a short clip");

  assert.equal(result, "https://cdn.example/result.mp4");
  assert.deepEqual(requests[0].body, {
    model: "agnes-video-2.5",
    mode: "text",
    prompt: "a short clip",
    seconds: 5,
    size: "720P",
    aspect_ratio: "9:16",
  });
  assert.equal(
    requests[1].url,
    "https://api.example/agnesapi?video_id=video-123&model_name=agnes-video-2.5",
  );
});
