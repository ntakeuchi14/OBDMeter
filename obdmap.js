// 地図オブジェクト (Web 版): Google マップ (JavaScript API) を Compose の画面の「後ろ」に置き、
// Compose 側で地図の場所だけ透明に抜いて見せる。現在地は Geolocation、向きは進行方向 (GPS の heading) が上
window.obdMap = (function () {
  var maps = {};
  var loading = null;
  var coords = null;
  var heading = 0;
  var geoState = 'waiting'; // waiting / ok / denied / unsupported
  var watchId = null;

  function key() { return window.OBDMETER_MAPS_KEY || ''; }
  // キーの設定の誤り (API が有効でない・制限に合わない など) は Google マップがここで知らせる
  var authFailed = false;
  window.gm_authFailure = function () { authFailed = true; };

  function load() {
    if (window.google && window.google.maps) return Promise.resolve();
    if (!loading) {
      loading = new Promise(function (res, rej) {
        window.__obdMapReady = function () { res(); };
        var s = document.createElement('script');
        s.src = 'https://maps.googleapis.com/maps/api/js?key=' + encodeURIComponent(key()) + '&callback=__obdMapReady&v=weekly';
        s.async = true;
        s.onerror = function () { rej(new Error('load')); };
        document.head.appendChild(s);
      });
    }
    return loading;
  }

  function startGeo() {
    if (watchId !== null) return;
    if (!navigator.geolocation) { geoState = 'unsupported'; return; }
    watchId = navigator.geolocation.watchPosition(function (p) {
      coords = p.coords;
      geoState = 'ok';
      // 動いているとき (約 5 km/h 以上) だけ向きを更新
      if (p.coords.heading !== null && !isNaN(p.coords.heading) && (p.coords.speed || 0) > 1.4) heading = p.coords.heading;
      for (var id in maps) apply(maps[id]);
    }, function (e) {
      if (e.code === 1) geoState = 'denied';
    }, { enableHighAccuracy: true, maximumAge: 1000, timeout: 20000 });
  }

  var DARK = [
    { elementType: 'geometry', stylers: [{ color: '#1d2329' }] },
    { elementType: 'labels.text.fill', stylers: [{ color: '#8a96a3' }] },
    { elementType: 'labels.text.stroke', stylers: [{ color: '#1d2329' }] },
    { featureType: 'poi', stylers: [{ visibility: 'off' }] },
    { featureType: 'transit', stylers: [{ visibility: 'off' }] },
    { featureType: 'road', elementType: 'geometry', stylers: [{ color: '#38414a' }] },
    { featureType: 'road', elementType: 'geometry.stroke', stylers: [{ color: '#212a33' }] },
    { featureType: 'road.highway', elementType: 'geometry', stylers: [{ color: '#5a4a3a' }] },
    { featureType: 'road.highway', elementType: 'geometry.stroke', stylers: [{ color: '#2a2420' }] },
    { featureType: 'water', elementType: 'geometry', stylers: [{ color: '#0e1a26' }] },
    { featureType: 'landscape.man_made', elementType: 'geometry', stylers: [{ color: '#232a31' }] }
  ];
  var NO_LABELS = [{ elementType: 'labels', stylers: [{ visibility: 'off' }] }];

  function create(id) {
    var outer = document.createElement('div');
    // Compose の画面 (canvas) より後ろ。地図の場所だけ Compose 側で透明に抜く
    outer.style.cssText = 'position:fixed;overflow:hidden;z-index:-1;left:0;top:0;width:0;height:0;pointer-events:none;';
    var tilt = document.createElement('div');
    tilt.style.cssText = 'position:absolute;left:50%;top:50%;width:0;height:0;';
    var inner = document.createElement('div');
    inner.style.cssText = 'position:absolute;';
    tilt.appendChild(inner);
    outer.appendChild(tilt);
    document.body.appendChild(outer);
    var m = { id: id, outer: outer, tiltEl: tilt, inner: inner, map: null, traffic: null, w: 0, h: 0,
      zoom: 16, tilt: 0, opts: null };
    maps[id] = m;
    load().then(function () {
      if (!maps[id]) return;
      m.map = new google.maps.Map(inner, {
        zoom: m.zoom, center: { lat: 35.681, lng: 139.767 }, disableDefaultUI: true, gestureHandling: 'none',
        keyboardShortcuts: false, clickableIcons: false, isFractionalZoomEnabled: true
      });
      m.traffic = new google.maps.TrafficLayer();
      applyOptions(m);
      apply(m);
    }, function () { m.failed = true; });
    startGeo();
    return m;
  }

  function applyOptions(m) {
    if (!m.map || !m.opts) return;
    var o = m.opts;
    var type = { SATELLITE: 'satellite', HYBRID: 'hybrid', TERRAIN: 'terrain' }[o.type] || 'roadmap';
    var styles = [];
    if (o.dark && (o.type === 'NORMAL' || o.type === 'PLAIN')) styles = styles.concat(DARK);
    if (o.type === 'PLAIN') styles = styles.concat(NO_LABELS);
    m.map.setOptions({ mapTypeId: type, styles: styles });
    m.traffic.setMap(o.traffic ? m.map : null);
  }

  // 地図を現在地へ。進行方向が上になるよう、地図の板を回す (傾きは CSS の奥行きで見せる)
  function apply(m) {
    var w = m.w, h = m.h;
    var t = Math.max(0, Math.min(67, m.tilt));
    // 回しても・傾けても隅が空かないように大きめに作る
    var side = Math.ceil(Math.sqrt(w * w + h * h) * (1 + t / 45));
    m.inner.style.width = side + 'px';
    m.inner.style.height = side + 'px';
    m.inner.style.left = (-side / 2) + 'px';
    m.inner.style.top = (-side / 2) + 'px';
    var hd = m.follow === false ? m.heading : heading;
    m.inner.style.transform = 'rotate(' + (-hd) + 'deg)';
    m.tiltEl.style.transform = 'perspective(' + Math.max(w, h) * 1.2 + 'px) rotateX(' + t + 'deg)';
    if (m.map) {
      if (coords && m.follow !== false) m.map.setCenter({ lat: coords.latitude, lng: coords.longitude });
      m.map.setZoom(m.zoom);
      google.maps.event.trigger(m.map, 'resize');
    }
  }

  return {
    hasKey: function () { return key().length > 0; },
    // 状態: nokey / loadfail / denied / unsupported / waiting / ok
    state: function (id) {
      if (!key()) return 'nokey';
      if (authFailed) return 'authfail';
      var m = maps[id];
      if (m && m.failed) return 'loadfail';
      return geoState;
    },
    speedKmh: function () { return coords && coords.speed !== null && !isNaN(coords.speed) ? coords.speed * 3.6 : -1; },
    place: function (id, x, y, w, h) {
      var m = maps[id] || create(id);
      m.outer.style.left = x + 'px'; m.outer.style.top = y + 'px';
      m.outer.style.width = w + 'px'; m.outer.style.height = h + 'px';
      if (m.outer.style.display === 'none') { m.outer.style.display = ''; apply(m); }
      if (m.w !== w || m.h !== h) { m.w = w; m.h = h; apply(m); }
    },
    options: function (id, dark, traffic, type, buildings) {
      var m = maps[id] || create(id);
      m.opts = { dark: dark, traffic: traffic, type: type, buildings: buildings };
      applyOptions(m);
    },
    camera: function (id, zoom, tilt) {
      var m = maps[id] || create(id);
      if (m.zoom === zoom && m.tilt === tilt) return;
      m.zoom = zoom; m.tilt = tilt;
      apply(m);
    },
    // 地図を動かす (画面の向きの px)。進行方向で地図を回しているので、地図の向きに直して動かす
    pan: function (id, dx, dy) {
      var m = maps[id];
      if (!m || !m.map) return;
      var h = (m.follow === false ? m.heading : heading) * Math.PI / 180;
      var x = dx * Math.cos(h) - dy * Math.sin(h);
      var y = dx * Math.sin(h) + dy * Math.cos(h);
      m.map.panBy(x, y);
    },
    // 現在地に追従するか (しないときは、その場所・向きのまま)
    follow: function (id, on) {
      var m = maps[id] || create(id);
      if (!on && m.follow !== false) m.heading = heading;
      m.follow = on;
      apply(m);
    },
    // ページを切り替えたとき: 地図は捨てずに隠す (戻ったら同じ地図をそのまま出す)
    hide: function (id) {
      var m = maps[id];
      if (m) m.outer.style.display = 'none';
    },
    show: function (id) {
      var m = maps[id];
      if (m && m.outer.style.display === 'none') { m.outer.style.display = ''; apply(m); }
    },
    remove: function (id) {
      var m = maps[id];
      if (!m) return;
      m.outer.remove();
      delete maps[id];
    }
  };
})();
