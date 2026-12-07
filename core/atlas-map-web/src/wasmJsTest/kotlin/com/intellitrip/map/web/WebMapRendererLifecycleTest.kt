// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.map.web

import com.intellitrip.map.CartoBasemapProvider
import kotlin.js.JsAny
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * W-09 browser lifecycle proof for [WebMapRenderer] in real ChromeHeadless.
 *
 * Boundary honesty: the MapLibre GL JS API surface is replaced by an
 * explicit stub installed on `globalThis.maplibregl` (the vendored
 * maplibre-gl.js is not on this module's test classpath, and headless
 * WebGL availability varies). Everything under test is real: the Kotlin
 * lifecycle logic, the queued-before-load flush semantics inside the
 * renderer's JS bridge, destroy idempotency, and remounting. The stub
 * only records MapLibre calls and fires `style.load` under test control.
 * [webglAvailabilityIsReported] prints whether this Chrome can create a
 * real WebGL context; that diagnostic is reported, not faked.
 */
class WebMapRendererLifecycleTest {

    @Test
    fun queuedUpdatesApplyOnStyleLoadDoubleDestroyIdempotentAndRemountWorks() {
        installMapLibreStub()
        makeContainer("atlas-map-test")
        val renderer = WebMapRenderer()
        renderer.mount("atlas-map-test")
        renderer.setStyle(CartoBasemapProvider.style(dark = false))

        // Before style load: updates queue JS-side, nothing applied yet.
        renderer.setSources(
            listOf(SourcePayload(WebLayer.STOPS, EMPTY_FEATURE_COLLECTION)),
            centerLon = -93.2650,
            centerLat = 44.9778,
            zoom = 12.0,
        )
        assertEquals(0, stubCallCount("addSource"))

        fireStyleLoad()
        assertEquals(4, stubCallCount("addSource"), "completeSources emits all four layers")
        assertTrue(stubSourceExists("STOPS"))

        renderer.setRadarOverlay(RadarOverlay("https://example.test/{z}/{x}/{y}.png", 0.5f))
        assertTrue(stubSourceExists("radar"))
        assertEquals(5, stubCallCount("addSource"))

        renderer.destroy()
        assertTrue(stubLastMapRemoved())
        assertTrue(atlasGlobalMapCleared())
        assertEquals(1, stubCallCount("remove"))

        // Double destroy is a safe no-op; post-dispose updates do not throw
        // and do not reach the destroyed map.
        renderer.destroy()
        renderer.setSources(
            listOf(SourcePayload(WebLayer.STOPS, EMPTY_FEATURE_COLLECTION)),
            centerLon = -93.2650,
            centerLat = 44.9778,
            zoom = 12.0,
        )
        renderer.setRadarOverlay(null)
        assertEquals(1, stubCallCount("remove"))
        assertEquals(5, stubCallCount("addSource"))

        // Remount on the same container creates a fresh map cleanly.
        renderer.mount("atlas-map-test")
        renderer.setStyle(CartoBasemapProvider.style(dark = false))
        assertEquals(2, stubMapCount())
        fireStyleLoad()
        renderer.setSources(
            listOf(SourcePayload(WebLayer.STOPS, EMPTY_FEATURE_COLLECTION)),
            centerLon = -93.2650,
            centerLat = 44.9778,
            zoom = 12.0,
        )
        assertTrue(stubSourceExists("STOPS"))

        renderer.destroy()
        assertTrue(stubLastMapRemoved())
    }

    @Test
    fun setStyleBeforeMountAndSourcesBeforeStyleThrow() {
        installMapLibreStub()
        makeContainer("atlas-map-test-2")
        val unmounted = WebMapRenderer()
        assertFailsWith<IllegalStateException> {
            unmounted.setStyle(CartoBasemapProvider.style(dark = false))
        }
        val mounted = WebMapRenderer()
        mounted.mount("atlas-map-test-2")
        assertFailsWith<IllegalStateException> {
            mounted.setSources(emptyList(), 0.0, 0.0, 10.0)
        }
        mounted.destroy()
    }

    @Test
    fun webglAvailabilityIsReported() {
        // Diagnostic boundary report (see class KDoc): whether this
        // ChromeHeadless can create a WebGL context. Printed for the run
        // log; the lifecycle suite above does not depend on it.
        println("WEBGL_AVAILABLE=" + webglAvailable())
    }

    private companion object {
        const val EMPTY_FEATURE_COLLECTION = """{"type":"FeatureCollection","features":[]}"""
    }
}

private fun installMapLibreStub(): Unit =
    js(
        """(() => {
        const calls = [];
        globalThis.__atlasStubCalls = calls;
        globalThis.__atlasStubMaps = [];
        class StubSource {
            constructor(id, spec) { this.id = id; this.data = spec.data || null; }
            setData(d) { this.data = d; calls.push(['setData', this.id]); }
        }
        class StubMap {
            constructor(opts) {
                this.opts = opts;
                this.handlers = {};
                this.sources = {};
                this.layers = {};
                this.removed = false;
                this.styleUrl = opts.style;
                globalThis.__atlasStubMaps.push(this);
                calls.push(['new', opts.container ? opts.container.id : '']);
            }
            on(ev, cb) { (this.handlers[ev] = this.handlers[ev] || []).push(cb); }
            __fire(ev) { (this.handlers[ev] || []).slice().forEach(cb => cb()); }
            getSource(id) { return this.sources[id] || null; }
            addSource(id, spec) { this.sources[id] = new StubSource(id, spec); calls.push(['addSource', id]); }
            removeSource(id) { delete this.sources[id]; calls.push(['removeSource', id]); }
            addLayer(spec) { this.layers[spec.id] = spec; calls.push(['addLayer', spec.id]); }
            getLayer(id) { return this.layers[id] || null; }
            removeLayer(id) { delete this.layers[id]; calls.push(['removeLayer', id]); }
            getStyle() { return { sources: {} }; }
            setStyle(url) { this.styleUrl = url; calls.push(['setStyle', url]); }
            setPaintProperty() {}
            easeTo(cam) { this.camera = cam; calls.push(['easeTo', '']); }
            remove() {
                this.removed = true;
                calls.push(['remove', '']);
                if (this.opts && this.opts.container) this.opts.container.innerHTML = '';
            }
        }
        globalThis.maplibregl = { Map: StubMap };
        return null;
    })()"""
    )

private fun makeContainer(containerId: String): Unit =
    js(
        """(() => {
        const d = document.createElement('div');
        d.id = containerId;
        document.body.appendChild(d);
        return null;
    })()"""
    )

private fun stubCallCount(tag: String): Int =
    js("globalThis.__atlasStubCalls.filter(c => c[0] === tag).length")

private fun stubMapCount(): Int = js("globalThis.__atlasStubMaps.length")

private fun stubLastMapRemoved(): Boolean =
    js(
        "globalThis.__atlasStubMaps.length > 0 && " +
            "globalThis.__atlasStubMaps[globalThis.__atlasStubMaps.length - 1].removed"
    )

private fun stubSourceExists(sourceId: String): Boolean =
    js(
        "globalThis.__atlasStubMaps.length > 0 && " +
            "!!globalThis.__atlasStubMaps[globalThis.__atlasStubMaps.length - 1].sources[sourceId]"
    )

private fun fireStyleLoad(): Unit =
    js("globalThis.__atlasStubMaps[globalThis.__atlasStubMaps.length - 1].__fire('style.load')")

private fun atlasGlobalMapCleared(): Boolean =
    js("typeof globalThis.__atlasMap === 'undefined'")

private fun webglAvailable(): Boolean =
    js(
        """(() => {
        try {
            const c = document.createElement('canvas');
            return !!(c.getContext('webgl2') || c.getContext('webgl'));
        } catch (e) {
            return false;
        }
    })()"""
    )
