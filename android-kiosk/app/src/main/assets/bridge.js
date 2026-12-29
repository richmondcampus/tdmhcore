/* TDMH kiosk bridge — injected by the Android app after every page load.
 *
 * The queuing page does not know it is running on a SUNMI terminal. This
 * script watches for a ticket being issued and sends it to the printer, so
 * tdmhcore.io/q stays an ordinary web page that can be edited at any time
 * without rebuilding the app.
 */
(function () {
  if (!window.TDMHKiosk || window.__tdmhBridge) return;
  window.__tdmhBridge = true;

  var auth = null;          // apikey / Authorization, taken from the page's own calls
  var names = {};           // service id -> name, remembered for the day

  var log = function (m) { try { console.log('[tdmh-kiosk] ' + m); } catch (e) {} };

  function headers(init) {
    var h = {};
    try {
      var src = (init && init.headers) || {};
      if (typeof Headers !== 'undefined' && src instanceof Headers) {
        src.forEach(function (v, k) { h[k.toLowerCase()] = v; });
      } else if (Array.isArray(src)) {
        src.forEach(function (p) { h[String(p[0]).toLowerCase()] = p[1]; });
      } else {
        Object.keys(src).forEach(function (k) { h[k.toLowerCase()] = src[k]; });
      }
    } catch (e) {}
    return h;
  }

  function remember(url, init) {
    var h = headers(init);
    if (h.apikey) {
      auth = {
        base: String(url).split('/rest/v1/')[0],
        apikey: h.apikey,
        token: h.authorization || ('Bearer ' + h.apikey)
      };
    }
  }

  function ask(path) {
    if (!auth) return Promise.resolve(null);
    return fetch(auth.base + '/rest/v1/' + path, {
      headers: { apikey: auth.apikey, Authorization: auth.token }
    }).then(function (r) { return r.ok ? r.json() : null; })
      .catch(function () { return null; });
  }

  function serviceName(id) {
    if (!id) return Promise.resolve('');
    if (names[id]) return Promise.resolve(names[id]);
    return ask('services?id=eq.' + encodeURIComponent(id) + '&select=name')
      .then(function (rows) {
        var n = rows && rows[0] && rows[0].name ? rows[0].name : '';
        if (n) names[id] = n;
        return n;
      });
  }

  function stamp(iso) {
    var d = iso ? new Date(iso) : new Date();
    if (isNaN(d.getTime())) d = new Date();
    try {
      return d.toLocaleString('en-PH', {
        month: 'short', day: 'numeric', year: 'numeric',
        hour: 'numeric', minute: '2-digit', hour12: true
      });
    } catch (e) { return d.toString(); }
  }

  /* Sends one ticket to the printer. Never throws into the page. */
  function printTicket(t) {
    if (!t || !t.number) return;
    serviceName(t.service_id)
      .then(function (name) {
        var payload = {
          number: String(t.number),
          service: name || '',
          window: '',
          issued: stamp(t.created_at)
        };
        setTimeout(function () {          // let the page finish its own render
          try {
            var err = window.TDMHKiosk.printTicket(JSON.stringify(payload));
            if (err) log('printer said: ' + err);
            window.dispatchEvent(new CustomEvent('tdmh-printed',
              { detail: { ok: !err, error: err || null, ticket: payload } }));
          } catch (e) { log('print call failed: ' + e); }
        }, 0);
      });
  }

  /* The page issues a number through PostgREST; catch the reply on its way back. */
  var realFetch = window.fetch.bind(window);
  window.fetch = function (input, init) {
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    try { if (url.indexOf('/rest/v1/') > -1) remember(url, init || (input && input.headers ? input : null)); } catch (e) {}

    var p = realFetch(input, init);
    if (url.indexOf('/rest/v1/rpc/issue_ticket') === -1) return p;

    return p.then(function (res) {
      try {
        res.clone().json().then(function (body) {
          var t = Array.isArray(body) ? body[0] : body;
          if (t && t.number) printTicket(t);
        }).catch(function () {});
      } catch (e) {}
      return res;
    });
  };

  /* Also available to call directly, if the page ever wants to:
     window.tdmhPrint({number:'LAB001', service:'Laboratory'})  */
  window.tdmhPrint = function (o) {
    try {
      return window.TDMHKiosk.printTicket(JSON.stringify({
        number: String(o.number || ''),
        service: o.service || '',
        window: o.window || '',
        issued: o.issued || stamp(null)
      }));
    } catch (e) { return String(e); }
  };

  window.tdmhKioskReady = true;
  log('ready, printer ' + (window.TDMHKiosk.printerReady() ? 'connected' : 'not connected yet'));
})();
