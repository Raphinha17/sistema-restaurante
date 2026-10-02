#!/usr/bin/env node
// Smoke del JavaScript real del modal; no requiere servidor ni base de datos.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const template = fs.readFileSync(path.join(__dirname,
  '../src/main/resources/templates/insumos/lista.html'), 'utf8');
const scripts = [...template.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)];
const script = scripts.map(match => match[1])
  .find(body => body.includes('function procesarPeticionSubReceta('));
assert.ok(script, 'No se encontró el script de producción');

let currentId = '00000000-0000-4000-8000-000000000001';
const token = { get value() { return currentId; }, set value(value) { currentId = value; } };
const content = {
  set innerHTML(html) {
    const next = html.match(/id="inputProductionRequestId" value="([^"]+)"/);
    if (next) currentId = next[1];
  }
};
const amount = { value: '1' };
const alerts = [];
const requests = [];
const responses = [];
class FormDataStub {
  constructor() { this.fields = new Map(); }
  append(name, value) { this.fields.set(name, String(value)); }
  get(name) { return this.fields.get(name); }
}
const context = {
  document: {
    addEventListener() {},
    getElementById(id) {
      return {
        inputProductionRequestId: token,
        inputProducir: amount,
        modalSubRecetaContent: content
      }[id];
    },
    querySelector() { return null; }
  },
  FormData: FormDataStub,
  fetch(_url, options) {
    requests.push(options.body.get('requestId'));
    return responses.shift()();
  },
  alert(message) { alerts.push(message); },
  console: { error() {} }
};
vm.runInNewContext(script, context);
context.abrirModalConfirmacion = (_message, callback) => callback();
context.refrescarTablaInsumos = () => {};

const firstId = currentId;
const secondId = '00000000-0000-4000-8000-000000000002';
const fragment = id => `<input id="inputProductionRequestId" value="${id}">`;
const flush = () => new Promise(resolve => setImmediate(resolve));
async function submit() {
  context.producirLoteModal(7, { innerHTML: 'Producir', disabled: false });
  await flush();
}

(async () => {
  responses.push(() => Promise.reject(new Error('respuesta perdida')));
  await submit();
  assert.equal(currentId, firstId, 'La red no confirmó el resultado');

  responses.push(() => Promise.resolve({ ok: false, redirected: false }));
  await submit();
  assert.equal(currentId, firstId, 'El error HTTP no debe cambiar el intento');

  responses.push(() => Promise.resolve({ ok: true, redirected: false,
    text: () => Promise.resolve(fragment(firstId)) }));
  await submit();
  assert.equal(currentId, firstId, 'El rechazo de negocio conserva el intento');

  responses.push(() => Promise.resolve({ ok: true, redirected: false,
    text: () => Promise.resolve(fragment(secondId)) }));
  await submit();
  assert.equal(currentId, secondId, 'El éxito confirmado entrega una clave nueva');

  responses.push(() => Promise.resolve({ ok: true, redirected: false,
    text: () => Promise.resolve(fragment(secondId)) }));
  await submit();
  assert.deepEqual(requests, [firstId, firstId, firstId, firstId, secondId]);
  assert.equal(alerts.length, 2);
  process.stdout.write('OK: red/error/rechazo conservan requestId; éxito confirmado inicia otro intento.\n');
})().catch(error => { console.error(error); process.exitCode = 1; });
