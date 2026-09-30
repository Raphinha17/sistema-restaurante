#!/usr/bin/env python3
"""POS client smoke test in disposable local Chromium; no app or database required."""
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import shutil
import subprocess
import tempfile
import threading


ROOT = Path(__file__).resolve().parents[1]
template = (ROOT / "src/main/resources/templates/pos/index.html").read_text()
script = template.split("<script>", 1)[1].split("</script>", 1)[0]
chromium = shutil.which("chromium") or shutil.which("google-chrome")
if chromium is None:
    raise SystemExit("Chromium is required for this optional POS browser smoke test")

fixture = r"""
<!doctype html><html><body>
<div id="cart-items"></div><div id="total"></div><div id="subtotal"></div>
<button id="btn-vender-final"></button><button id="btn-dividir"></button>
<form id="checkout-form"><input name="idempotencyKey" value="00000000-0000-4000-8000-000000000001">
<div id="hidden-inputs"></div><input id="field-metodoPago" name="metodoPago">
<input id="field-montoEfectivo" name="montoEfectivo"><input id="field-montoTarjeta" name="montoTarjeta">
<input id="field-clienteId" name="clienteId"></form>
<select id="select-cliente"><option value=""></option><option value="7">Cliente de prueba</option></select>
<div id="modalPago"></div><div id="modalDividir"></div>
<div id="modal-total-display"></div><div id="tarjeta-total-display"></div>
<div id="quick-cash-btns"></div><input id="inp-efectivo-total"><div id="cambio-display"></div>
<input id="inp-mixto-tarjeta"><div id="mixto-efectivo-display"></div><div id="mixto-alerta"></div>
<button id="btn-confirmar-pago"></button>
<div id="tab-efectivo"></div><div id="tab-tarjeta"></div><div id="tab-mixto"></div>
<div id="panel-efectivo"></div><div id="panel-tarjeta"></div><div id="panel-mixto"></div>
<div id="split-items-container"></div><div id="split-total-display"></div>
<button id="retry-split-payment" class="d-none"></button>
<script>window.bootstrap = { Modal: class { show() {} hide() {} static getInstance() { return { hide() {} }; } } };</script>
<script>__POS_SCRIPT__</script>
<script>
document.addEventListener('DOMContentLoaded', () => {
  try {
    const check = (ok, message) => { if (!ok) throw Error(message); };
    const form = document.getElementById('checkout-form');
    let submitted = [];
    let alerts = [];
    window.alert = message => alerts.push(message);
    form.submit = () => submitted.push(new FormData(form));
    const item = (id, cantidad, nota = '') => ({id, name:'Platillo '+id, price:20,
      puntosPrecio:0, cantidad, canjeado:false, nota});
    const result = (kind, key) => {
      document.querySelectorAll('#pos-sale-success,#pos-sale-error').forEach(node => node.remove());
      const node = document.createElement('div');
      node.id = kind === 'success' ? 'pos-sale-success' : 'pos-sale-error';
      node.dataset.saleKey = key;
      document.body.appendChild(node);
      document.dispatchEvent(new Event('DOMContentLoaded'));
    };

    cart = [item(1, 1), item(2, 1)];
    renderCart();
    const note = document.querySelector('#cart-items input[placeholder]');
    const special = '" & <img src=x onerror="window.injected=1"> á';
    note.value = special;
    note.dispatchEvent(new Event('input'));
    check(JSON.parse(sessionStorage.getItem('pos_cart'))[0].nota === special,
      'note was not saved as typed');
    check(document.querySelectorAll('#cart-items img').length === 0 && !window.injected,
      'note was interpreted as HTML');
    check([...document.querySelectorAll('#hidden-inputs [name=notas]')].map(n => n.value)
      .join('|') === special + '|', 'empty and special notes lost their positions');

    cart = [item(1, 1)];
    renderCart();
    selectPaymentTab('tarjeta');
    confirmarPago();
    const simpleKey = pendingSale.key;
    check(submitted.length === 1 && submitted[0].get('notas') === '',
      'single empty note not submitted');
    check(JSON.parse(sessionStorage.getItem('pos_cart')).length === 1,
      'cart removed before server result');
    cart[0].nota = 'edited while result unknown';
    renderCart();
    confirmarPago();
    check(submitted.length === 1 && alerts.length === 1,
      'changed payload was sent while prior result is unknown');
    cart[0].nota = '';
    renderCart();
    result('error', simpleKey);
    check(cart.length === 1 && pendingSale.failed, 'failed simple sale lost the cart');
    selectPaymentTab('tarjeta');
    confirmarPago();
    check(pendingSale.key === simpleKey, 'same payload retry changed idempotency key');
    result('success', simpleKey);
    check(cart.length === 0 && sessionStorage.getItem('pos_pending_sale') === null,
      'accepted simple sale was not committed');

    cart = [item(1, 2, special), item(2, 1)];
    renderCart();
    abrirModalDividir();
    changeSplitQty(0, 1);
    procesarSubcuenta();
    document.getElementById('select-cliente').value = '7';
    selectPaymentTab('tarjeta');
    confirmarPago();
    const splitKey = pendingSale.key;
    check(cart[0].cantidad === 2 && JSON.parse(sessionStorage.getItem('pos_cart'))[0].cantidad === 2,
      'split reduced cart before acceptance');
    check(submitted.at(-1).get('notas') === special, 'split note changed on submit');
    result('error', splitKey);
    check(cart[0].cantidad === 2 && splitCartToPay[0].cantidad === 1 &&
      splitSelection[0].qtySelected === 1, 'failed split lost exact subaccount');
    check(document.getElementById('select-cliente').value === '7', 'failed split lost client');
    abrirModalPago(true);
    check(currentPaymentTab === 'tarjeta', 'failed split lost payment method');
    confirmarPago();
    check(pendingSale.key === splitKey, 'split retry changed idempotency key');
    result('success', splitKey);
    check(cart[0].cantidad === 1 && cart[1].cantidad === 1 &&
      sessionStorage.getItem('pos_pending_sale') === null,
      'accepted split removed wrong items');
    document.body.dataset.smoke = 'PASS';
  } catch (error) {
    document.body.dataset.smoke = 'FAIL: ' + error.message;
  }
}, { once: true });
</script></body></html>
""".replace("__POS_SCRIPT__", script)

with tempfile.TemporaryDirectory(prefix="ventro-pos-browser-") as directory:
    Path(directory, "index.html").write_text(fixture)
    class QuietHandler(SimpleHTTPRequestHandler):
        def __init__(self, *args, **kwargs):
            super().__init__(*args, directory=directory, **kwargs)

        def log_message(self, *args):
            pass

    handler = QuietHandler
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        completed = subprocess.run([
            chromium, "--headless", "--no-sandbox", "--disable-gpu",
            "--disable-dev-shm-usage", f"--user-data-dir={directory}/profile",
            "--virtual-time-budget=5000", "--dump-dom",
            f"http://127.0.0.1:{server.server_port}/index.html"
        ], text=True, capture_output=True, timeout=30)
        if completed.returncode != 0 or 'data-smoke="PASS"' not in completed.stdout:
            marker = completed.stdout.split('data-smoke="')[-1].split('"')[0]
            raise SystemExit(f"POS browser smoke failed: {marker or completed.stderr[-800:]}")
        print("POS browser smoke PASS: notes, failure/retry, split, idempotency key")
    finally:
        server.shutdown()
