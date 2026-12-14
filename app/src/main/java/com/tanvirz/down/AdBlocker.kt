package com.tanvirz.down

object AdBlocker {
    private val hosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "adservice.google.com", "adnxs.com", "adsrvr.org", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "pubmatic.com",
        "rubiconproject.com", "openx.net", "advertising.com", "adform.net",
        "popads.net", "popcash.net", "propellerads.com", "exoclick.com",
        "juicyads.com", "trafficjunky.net", "clickadu.com", "adsterra.com",
        "hilltopads.net", "revcontent.com", "mgid.com", "zedo.com",
        "scorecardresearch.com", "quantserve.com", "moatads.com",
        "amazon-adsystem.com", "facebook.net", "adcolony.com", "unityads.unity3d.com",
        "applovin.com", "inmobi.com", "smaato.net", "yieldmo.com", "onclkds.com",
        "ad.doubleclick.net", "bidswitch.net", "casalemedia.com", "contextweb.com"
    )

    fun shouldBlock(url: String?): Boolean {
        val host = try { java.net.URI(url ?: return false).host?.lowercase() } catch (e: Exception) { null }
            ?: return false
        return hosts.any { host == it || host.endsWith(".$it") }
    }

    const val HIDE_JS = """
(function(){
  var css = '.adsbygoogle,[id*="google_ads"],[id^="ad-"],[id^="ads-"],[class*="ad-banner"],' +
    '[class*="adBanner"],[class*="sponsored"],ins.adsbygoogle,iframe[src*="doubleclick"],' +
    'iframe[src*="ads"],div[data-ad],a[href*="doubleclick.net"]{display:none!important}';
  var s = document.createElement('style'); s.innerHTML = css; document.head.appendChild(s);
  window.open = function(){ return null; };
})();
"""
}
