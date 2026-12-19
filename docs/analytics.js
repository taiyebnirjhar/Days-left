/* Lockin site analytics: OFF until an id is filled in below, and then only after the visitor says yes.
   Fill in what you use (leave '' for the rest):
     gtmId     'GTM-XXXXXXX'   Google Tag Manager container (put Google Analytics 4 / Search Console tags inside it)
     posthogKey 'phc_...'      PostHog project API key (a public key, meant to be in the page)
     posthogHost 'https://us.i.posthog.com' or 'https://eu.i.posthog.com'
   Nothing here touches the Android app: the app sends nothing anywhere. */
(function () {
  var CFG = { gtmId: '', posthogKey: '', posthogHost: 'https://us.i.posthog.com' };
  var KEY = 'lockin_consent';
  var on = !!(CFG.gtmId || CFG.posthogKey);
  window.dataLayer = window.dataLayer || [];
  function get() { try { return localStorage.getItem(KEY); } catch (e) { return null; } }
  function set(v) { try { localStorage.setItem(KEY, v); } catch (e) {} }
  var dnt = navigator.doNotTrack === '1' || window.doNotTrack === '1' || navigator.globalPrivacyControl === true;

  /* one call for every event; a no-op until tracking is loaded */
  var loaded = false;
  window.lockinTrack = function (name, props) {
    if (!loaded) return;
    try { window.dataLayer.push(Object.assign({ event: name }, props || {})); } catch (e) {}
    try { if (window.posthog && CFG.posthogKey) window.posthog.capture(name, props || {}); } catch (e) {}
  };

  function load() {
    if (loaded || !on || dnt) return;
    loaded = true;
    if (CFG.gtmId) {
      window.dataLayer.push({ 'gtm.start': Date.now(), event: 'gtm.js' });
      var s = document.createElement('script'); s.async = true;
      s.src = 'https://www.googletagmanager.com/gtm.js?id=' + encodeURIComponent(CFG.gtmId);
      document.head.appendChild(s);
    }
    if (CFG.posthogKey) {
      !function(t,e){var o,n,p,r;e.__SV||(window.posthog=e,e._i=[],e.init=function(i,s,a){function g(t,e){var o=e.split(".");2==o.length&&(t=t[o[0]],e=o[1]),t[e]=function(){t.push([e].concat(Array.prototype.slice.call(arguments,0)))}}(p=t.createElement("script")).type="text/javascript",p.crossOrigin="anonymous",p.async=!0,p.src=s.api_host.replace(".i.posthog.com","-assets.i.posthog.com")+"/static/array.js",(r=t.getElementsByTagName("script")[0]).parentNode.insertBefore(p,r);var u=e;for(void 0!==a?u=e[a]=[]:a="posthog",u.people=u.people||[],u.toString=function(t){var e="posthog";return"posthog"!==a&&(e+="."+a),t||(e+=" (stub)"),e},u.people.toString=function(){return u.toString(1)+".people (stub)"},o="init capture register register_once register_for_session unregister unregister_for_session getFeatureFlag getFeatureFlagPayload isFeatureEnabled reloadFeatureFlags updateEarlyAccessFeatureEnrollment getEarlyAccessFeatures on onFeatureFlags onSessionId getSurveys getActiveMatchingSurveys renderSurvey canRenderSurvey getNextSurveyStep identify setPersonProperties group resetGroups setPersonPropertiesForFlags resetPersonPropertiesForFlags setGroupPropertiesForFlags resetGroupPropertiesForFlags reset get_distinct_id getGroups get_session_id get_session_replay_url alias set_config startSessionRecording stopSessionRecording sessionRecordingStarted captureException loadToolbar get_property getSessionProperty createPersonProfile opt_in_capturing opt_out_capturing has_opted_in_capturing has_opted_out_capturing clear_opt_in_out_capturing debug".split(" "),n=0;n<o.length;n++)g(u,o[n]);e._i.push([i,s,a])},e.__SV=1)}(document,window.posthog||[]);
      window.posthog.init(CFG.posthogKey, { api_host: CFG.posthogHost, person_profiles: 'identified_only', persistence: 'localStorage+cookie' });
    }
    events();
  }

  /* what is worth knowing: downloads, outbound clicks, how far people read */
  function events() {
    document.addEventListener('click', function (e) {
      var a = e.target.closest && e.target.closest('a');
      if (!a) return;
      if (a.hasAttribute('data-dl')) window.lockinTrack('download_click', { where: a.closest('section,header,footer,article') ? (a.closest('section,header,footer,article').id || a.closest('section,header,footer,article').tagName.toLowerCase()) : 'page' });
      else if (a.host && a.host !== location.host) window.lockinTrack('outbound_click', { host: a.host });
    });
    var seen = {};
    if ('IntersectionObserver' in window) {
      var io = new IntersectionObserver(function (es) {
        es.forEach(function (x) { if (x.isIntersecting && !seen[x.target.id]) { seen[x.target.id] = 1; window.lockinTrack('section_view', { section: x.target.id }); } });
      }, { threshold: 0.4 });
      [].forEach.call(document.querySelectorAll('main section[id]'), function (s) { io.observe(s); });
    }
  }

  function banner() {
    var d = document.createElement('div'); d.className = 'consent'; d.setAttribute('role', 'dialog'); d.setAttribute('aria-label', 'Analytics');
    d.innerHTML = '<p>May I count visits to this page to see what helps people? No ads, nothing sold, and the Lockin app itself sends nothing. <a href="/privacy.html">Details</a></p><div class="row"><button class="ok" type="button">Yes, count me</button><button class="no" type="button">No thanks</button></div>';
    d.querySelector('.ok').onclick = function () { set('yes'); d.remove(); load(); };
    d.querySelector('.no').onclick = function () { set('no'); d.remove(); };
    document.body.appendChild(d);
  }

  window.lockinConsentReset = function () { set(''); location.reload(); };
  if (!on || dnt) return;
  var c = get();
  if (c === 'yes') load(); else if (c !== 'no') banner();
})();
