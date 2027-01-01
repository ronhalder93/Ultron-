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

test("image-edit requests send every reference as a repeated image field", async () => {
  let requestBody;
  const context = {
    FormData,
    Blob,
    U: (_provider, route) => `https://api.example${route}`,
    dataUrlToBlob: () => new Blob(["ref"], { type: "image/jpeg" }),
    fetch: async (_url, options) => {
      requestBody = options.body;
      return {
        ok: true,
        json: async () => ({ data: [{ url: "https://api.example/image.png" }] }),
      };
    },
    readImgJson: async (response) => (await response.json()).data[0].url,
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("async function editRequest(", "async function genRequest")}\nthis.run = editRequest;`,
    context,
  );

  const result = await context.run(
    { apiKey: "test-key" },
    "portrait",
    ["data:image/jpeg;base64,AA==", "data:image/jpeg;base64,AQ=="],
    "image-edit-model",
    "1024x1024",
  );

  assert.equal(result, "https://api.example/image.png");
  assert.equal(requestBody.getAll("image").length, 2);
  assert.deepEqual(requestBody.getAll("image[]"), []);
});

test("failed reference requests never fall back to an unreferenced random image", async () => {
  const requests = [];
  const state = { blocked: [], unc: 0, nude: 0, gen: { size: "1024x1024" } };
  const context = {
    S: state,
    prov: () => ({ models: { nsfwImage: [] } }),
    modelFor: () => "image-model",
    editRequest: async () => {
      throw new Error("edit endpoint unavailable");
    },
    refsToText: async () => "distinctive face, hairstyle, skin tone",
    buildImgPrompt: (prompt) => prompt,
    imgSize: () => "1024x1024",
    toast: () => {},
    save: () => {},
    H: () => ({ "Content-Type": "application/json" }),
    U: () => "https://api.example/images/generations",
    blockField: (key) => {
      if (!state.blocked.includes(key)) state.blocked.push(key);
    },
    fetch: async (_url, options) => {
      const body = JSON.parse(options.body);
      requests.push(body);
      const refField = ["image", "reference_images", "ref_images", "image_urls"]
        .find((key) => body[key] !== undefined);
      if (refField) {
        return {
          ok: false,
          status: 400,
          text: async () => JSON.stringify({ param: refField, message: "unsupported" }),
        };
      }
      return {
        ok: true,
        json: async () => ({ data: [{ url: "https://api.example/random.png" }] }),
      };
    },
    readImgJson: async (response) => (await response.json()).data[0].url,
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("const REF_FIELDS =", "async function refsToText")}\n` +
      `${sourceBetween("async function genImage(", "function deepFind")}\nthis.run = genImage;`,
    context,
  );

  await assert.rejects(
    context.run("character portrait", {
      refs: ["data:image/jpeg;base64,AA=="],
    }),
    /bina character reference ke generate nahi ki/,
  );

  assert.ok(requests.length > 0);
  assert.ok(requests.every((body) =>
    ["image", "image[]", "reference_images", "ref_images", "image_urls"]
      .some((key) => body[key] !== undefined),
  ));
  assert.ok(!state.blocked.some((key) =>
    ["image", "image[]", "reference_images", "ref_images", "image_urls"].includes(key),
  ));
});

test("chat retries the next configured model after a server error", async () => {
  const state = {
    sel: { chat: "agnes-2.5-flash" },
    unc: 0,
    gen: { temp: 0.7, max: 2048, codeMax: 4096 },
  };
  const models = [];
  const toasts = [];
  const context = {
    S: state,
    AbortController,
    TextDecoder,
    prov: () => ({ apiKey: "test-key", models: { chat: ["agnes-2.5-flash", "agnes-2.0-flash"] } }),
    U: () => "https://api.example/chat/completions",
    H: () => ({ Authorization: "Bearer test-key" }),
    save: () => {},
    toast: (message) => toasts.push(message),
    fetch: async (_url, options) => {
      models.push(JSON.parse(options.body).model);
      if (models.length === 1) {
        return { ok: false, status: 500, text: async () => "temporarily unavailable" };
      }
      return { ok: true, body: { getReader: () => ({ read: async () => ({ done: true }) }) } };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function modelCandidates(", "/* ============ image gen ============")}\n` +
      "this.run = streamChat;",
    context,
  );

  await context.run([], "chat", () => {});

  assert.deepEqual(models, ["agnes-2.5-flash", "agnes-2.0-flash"]);
  assert.equal(state.sel.chat, "agnes-2.0-flash");
  assert.ok(toasts.some((message) => message.includes("trying agnes-2.0-flash")));
});

test("character-photo vision retries the next configured chat model", async () => {
  const state = { sel: { chat: "agnes-2.5-flash" } };
  const models = [];
  const context = {
    S: state,
    prov: () => ({
      apiKey: "test-key",
      models: { chat: ["agnes-2.5-flash", "agnes-2.0-flash"] },
    }),
    U: () => "https://api.example/chat/completions",
    H: () => ({ Authorization: "Bearer test-key" }),
    save: () => {},
    toast: () => {},
    fetch: async (_url, options) => {
      models.push(JSON.parse(options.body).model);
      if (models.length === 1) {
        return { ok: false, status: 500, text: async () => "temporarily unavailable" };
      }
      return {
        ok: true,
        json: async () => ({ choices: [{ message: { content: "same hair and face" } }] }),
      };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function modelCandidates(", "/* ============ image gen ============")}\n` +
      "this.run = describeRef;",
    context,
  );

  const result = await context.run("data:image/jpeg;base64,AA==");

  assert.equal(result, "same hair and face");
  assert.deepEqual(models, ["agnes-2.5-flash", "agnes-2.0-flash"]);
  assert.equal(state.sel.chat, "agnes-2.0-flash");
});

test("chat stops on a 429 without sending fallback requests", async () => {
  const requests = [];
  const context = {
    S: { sel: { chat: "agnes-2.5-flash" }, unc: 0, gen: { temp: 0.7, max: 2048, codeMax: 4096 } },
    AbortController,
    TextDecoder,
    prov: () => ({ apiKey: "test-key", models: { chat: ["agnes-2.5-flash", "agnes-2.0-flash"] } }),
    U: () => "https://api.example/chat/completions",
    H: () => ({ Authorization: "Bearer test-key" }),
    save: () => {},
    toast: () => {},
    fetch: async (_url, options) => {
      requests.push(JSON.parse(options.body).model);
      return {
        ok: false,
        status: 429,
        text: async () => JSON.stringify({ error: { message: "free user API rate limit" } }),
      };
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function modelCandidates(", "/* ============ image gen ============")}\n` +
      "this.run = streamChat;",
    context,
  );

  await assert.rejects(
    context.run([], "chat", () => {}),
    /rate limit reached \(HTTP 429\).*free user API rate limit/,
  );
  assert.deepEqual(requests, ["agnes-2.5-flash"]);
});

test("a character image-edit 429 skips the extra vision API request", async () => {
  let visionCalls = 0;
  const context = {
    S: { unc: 0, nude: 0, blocked: [], gen: { size: "1024x1024" } },
    prov: () => ({ models: { nsfwImage: [] } }),
    modelFor: () => "image-model",
    editRequest: async () => {
      throw new Error("Character image edit stopped: Agnes API rate limit reached (HTTP 429).");
    },
    refsToText: async () => {
      visionCalls++;
      return "description";
    },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("async function genImage(", "function deepFind")}\nthis.run = genImage;`,
    context,
  );

  await assert.rejects(
    context.run("character portrait", { refs: ["data:image/jpeg;base64,AA=="] }),
    /rate limit reached \(HTTP 429\)/,
  );
  assert.equal(visionCalls, 0);
});

test("image generation reports the Agnes quota limit instead of a generic HTTP error", async () => {
  const context = {
    REF_FIELDS: ["image", "reference_images"],
    H: () => ({ Authorization: "Bearer test-key" }),
    U: () => "https://api.example/images/generations",
    fetch: async () => ({
      ok: false,
      status: 429,
      text: async () => JSON.stringify({ error: { message: "free users have a request limit" } }),
    }),
    blockField: () => {},
    S: { blocked: [] },
  };
  vm.createContext(context);
  vm.runInContext(
    `${sourceBetween("function apiFailure(", "async function streamChat")}\n` +
      `${sourceBetween("const REF_FIELDS =", "async function refsToText")}\n` +
      "this.run = genRequest;",
    context,
  );

  await assert.rejects(
    context.run({ apiKey: "test-key" }, { model: "image-model", prompt: "portrait" }),
    /rate limit reached \(HTTP 429\).*free users have a request limit/,
  );
});
