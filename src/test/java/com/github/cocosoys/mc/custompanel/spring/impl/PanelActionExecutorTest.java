package com.github.cocosoys.mc.custompanel.spring.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelAction;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelEvent;
import com.github.cocosoys.mc.soyshttpovermc.api.HttpClientApi;
import com.github.cocosoys.mc.soyshttpovermc.orm.DATA;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;
import com.github.cocosoys.mc.soyshttpovermc.web.ApiInfo;
import com.github.cocosoys.mc.soyshttpovermc.web.HttpResponse;
import com.github.cocosoys.mc.soyshttpovermc.web.gateway.policy.auth.issuer.CredentialPresentation;

/**
 * 动作执行引擎纯 JVM 单测：不发起真实网络请求（仅使用数字 IP 字面量避免 DNS 外呼）、不依赖 Bukkit 运行时。
 */
public class PanelActionExecutorTest {

    private final PanelActionServiceImpl service = new PanelActionServiceImpl(null);

    @Test
    public void credentialHeadersHandlesApiKeyBearerBasicCookieAndNull() {
        Map<String, String> empty = PanelActionServiceImpl.credentialHeaders(null);
        assertTrue(empty.isEmpty());

        Map<String, String> cookies = new LinkedHashMap<>();
        cookies.put("sid", "s1");
        cookies.put("token", "t2");
        CredentialPresentation all = new CredentialPresentation("ak-1", "bt-1", "u", "p", cookies);
        Map<String, String> h1 = PanelActionServiceImpl.credentialHeaders(all);
        assertEquals("ak-1", h1.get("X-API-Key"));
        assertEquals("Bearer bt-1", h1.get("Authorization"));
        assertEquals("sid=s1; token=t2", h1.get("Cookie"));

        CredentialPresentation basic = new CredentialPresentation(null, null, "alice", "pw", null);
        Map<String, String> h2 = PanelActionServiceImpl.credentialHeaders(basic);
        String expectedBasic = "Basic " + java.util.Base64.getEncoder()
                .encodeToString("alice:pw".getBytes(StandardCharsets.UTF_8));
        assertEquals(expectedBasic, h2.get("Authorization"));
        assertFalse(h2.containsKey("X-API-Key"));
    }

    @Test
    public void resolveLocalEndpointPrefixesAndConcretePaths() {
        List<ApiInfo> endpoints = Arrays.asList(
                api("GET", "/api/plugins/CustomPanel/panel/page/schema/{pageId}"),
                api("GET", "/api/plugins/CustomPanel/panel/action/types"),
                api("POST", "/api/other"));

        PanelActionServiceImpl.LocalRoute bare = PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/panel/page/schema/42?x=1", "/api", "CustomPanel", endpoints);
        assertTrue(bare.found);
        assertEquals("/api/plugins/CustomPanel/panel/page/schema/42?x=1", bare.path);
        assertFalse(bare.path.contains("{pageId}"));

        // 模板路径用具体值命中时返回具体路径，不返回 {xxx} 字面量
        PanelActionServiceImpl.LocalRoute tpl = PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/api/plugins/CustomPanel/panel/page/schema/99", "/api", "CustomPanel", endpoints);
        assertTrue(tpl.found);
        assertEquals("/api/plugins/CustomPanel/panel/page/schema/99", tpl.path);

        // 已带 /api 或 /plugins/ 不重复拼接
        PanelActionServiceImpl.LocalRoute full = PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/api/plugins/CustomPanel/panel/action/types", "/api", "CustomPanel", endpoints);
        assertTrue(full.found);
        assertEquals("/api/plugins/CustomPanel/panel/action/types", full.path);

        PanelActionServiceImpl.LocalRoute pluginsOnly = PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/plugins/CustomPanel/panel/action/types", "/api", "CustomPanel", endpoints);
        assertTrue(pluginsOnly.found);
        assertEquals("/api/plugins/CustomPanel/panel/action/types", pluginsOnly.path);

        PanelActionServiceImpl.LocalRoute otherPlugin = PanelActionServiceImpl.resolveLocalEndpoint(
                "POST", "/api/other", "/api", "CustomPanel", endpoints);
        assertTrue(otherPlugin.found);
        assertEquals("/api/other", otherPlugin.path);
    }

    @Test
    public void resolveLocalEndpointRejectsMethodMismatchAndUnknownRoute() {
        List<ApiInfo> endpoints = Collections.singletonList(api("GET", "/api/plugins/CustomPanel/panel/action/types"));
        assertFalse(PanelActionServiceImpl.resolveLocalEndpoint(
                "DELETE", "/panel/action/types", "/api", "CustomPanel", endpoints).found);
        assertFalse(PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/panel/nope", "/api", "CustomPanel", endpoints).found);
        assertFalse(PanelActionServiceImpl.resolveLocalEndpoint(
                "GET", "/panel/action/types", "/api", "CustomPanel", null).found);
    }

    @Test
    public void convertInternalResultPreservesInnerAjaxResult() {
        AjaxResult inner = AjaxResult.error(403, "内层拒绝");
        assertSame(inner, PanelActionServiceImpl.convertInternalResult(inner));

        AjaxResult nullConverted = PanelActionServiceImpl.convertInternalResult(null);
        assertEquals(AjaxResult.ERROR, nullConverted.getCode());

        Map<String, Object> rawMap = new LinkedHashMap<>();
        rawMap.put("ok", true);
        AjaxResult wrapped = PanelActionServiceImpl.convertInternalResult(rawMap);
        assertEquals(AjaxResult.SUCCESS, wrapped.getCode());
        assertSame(rawMap, wrapped.getData());
    }

    @Test
    public void isBlockedAddressBlocksPrivateButNotPublicLookalikes() throws Exception {
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(127, 0, 0, 1)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(0, 0, 0, 0)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(10, 1, 2, 3)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(172, 16, 0, 1)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(192, 168, 1, 1)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(ip(169, 254, 1, 1)));

        assertFalse(PanelActionServiceImpl.isBlockedAddress(ip(8, 8, 8, 8)));
        assertFalse(PanelActionServiceImpl.isBlockedAddress(ip(192, 1, 1, 1)));
        assertFalse(PanelActionServiceImpl.isBlockedAddress(ip(169, 1, 1, 1)));
        assertFalse(PanelActionServiceImpl.isBlockedAddress(ip(172, 32, 0, 1)));

        byte[] ula = new byte[16];
        ula[0] = (byte) 0xFD;
        ula[15] = 1;
        assertTrue(PanelActionServiceImpl.isBlockedAddress(InetAddress.getByAddress(ula)));
        assertTrue(PanelActionServiceImpl.isBlockedAddress(null));
    }

    @Test
    public void assembleContextOverwritesForgedAuthorityFields() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("name", "hello");
        params.put("operator", "FakeAdmin");
        params.put("player", "FakeAdmin");
        params.put("pageId", "999");
        Map<String, Object> recordData = new LinkedHashMap<>();
        recordData.put("name", "fromRecord");
        recordData.put("amount", 12);

        Map<String, String> ctx = PanelActionServiceImpl.assembleContext(params, recordData, 7L, 5L, "RealSteve");
        assertEquals("hello", ctx.get("name"));
        assertEquals("12", ctx.get("amount"));
        assertEquals("RealSteve", ctx.get("operator"));
        assertEquals("RealSteve", ctx.get("player"));
        assertEquals("7", ctx.get("pageId"));
        assertEquals("5", ctx.get("recordId"));

        Map<String, String> nullOp = PanelActionServiceImpl.assembleContext(params, null, 7L, null, null);
        assertEquals("", nullOp.get("operator"));
        assertEquals("", nullOp.get("player"));
        assertFalse(nullOp.containsKey("recordId"));

        assertEquals("v-1", PanelActionServiceImpl.interpolate("{k}", Collections.singletonMap("k", "v-1")));
        assertEquals("{missing}", PanelActionServiceImpl.interpolate("{missing}", Collections.<String, String>emptyMap()));
        assertEquals("POST", PanelActionServiceImpl.splitMethodTarget("post /a/b")[0]);
        assertEquals("/a/b", PanelActionServiceImpl.splitMethodTarget("POST /a/b")[1]);
        assertEquals("GET", PanelActionServiceImpl.splitMethodTarget("https://example.com")[0]);
    }

    @Test
    public void interpolateUrlEncodesValuesWithoutEncodingMethodPrefix() throws Exception {
        Map<String, String> ctx = Collections.singletonMap("name", "张三&A B");
        String encoded = java.net.URLEncoder.encode("张三&A B", "UTF-8");
        assertEquals("POST http://8.8.8.8/hook?name=" + encoded,
                PanelActionServiceImpl.interpolateUrl("POST http://8.8.8.8/hook?name={name}", ctx));
        // 命令插值保持原文，不做 URL 编码
        assertEquals("say 张三&A B", PanelActionServiceImpl.interpolate("say {name}", ctx));
        assertEquals("http://8.8.8.8/{missing}",
                PanelActionServiceImpl.interpolateUrl("http://8.8.8.8/{missing}", ctx));

        HttpClientApi client = mock(HttpClientApi.class);
        when(client.sendHttp(eq("GET"), anyString(), anyMap(), nullable(byte[].class)))
                .thenReturn(new HttpResponse(200, new LinkedHashMap<String, String>(), "ok".getBytes(StandardCharsets.UTF_8)));
        PanelAction a = action(PanelAction.ActionType.HTTP, "http://8.8.8.8/hook?name={name}");
        AjaxResult r = service.executeHttp(client, a, ctx);
        assertEquals(AjaxResult.SUCCESS, r.getCode());
        verify(client).sendHttp(eq("GET"), eq("http://8.8.8.8/hook?name=" + encoded), anyMap(), nullable(byte[].class));
    }

    @Test
    public void executeHttpBlocksLoopbackWithoutSending() {
        HttpClientApi client = mock(HttpClientApi.class);
        PanelAction a = action(PanelAction.ActionType.HTTP, "GET http://127.0.0.1:8080/internal");
        AjaxResult r1 = service.executeHttp(client, a, Collections.<String, String>emptyMap());
        assertEquals(AjaxResult.ERROR, r1.getCode());

        a.setActionTarget("http://localhost/admin");
        AjaxResult r2 = service.executeHttp(client, a, Collections.<String, String>emptyMap());
        assertEquals(AjaxResult.ERROR, r2.getCode());

        a.setActionTarget("http://192.168.1.5/api");
        AjaxResult r3 = service.executeHttp(client, a, Collections.<String, String>emptyMap());
        assertEquals(AjaxResult.ERROR, r3.getCode());

        verify(client, never()).sendHttp(anyString(), anyString(), anyMap(), nullable(byte[].class));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void executeHttpReturnsRealBodyWithoutCallerCredentials() throws Exception {
        HttpClientApi client = mock(HttpClientApi.class);
        byte[] respBody = "{\"blocked\":true,\"reason\":\"no stock\"}".getBytes(StandardCharsets.UTF_8);
        when(client.sendHttp(eq("POST"), eq("http://8.8.8.8/api"), anyMap(), nullable(byte[].class)))
                .thenReturn(new HttpResponse(200, new LinkedHashMap<String, String>(), respBody));

        PanelAction a = action(PanelAction.ActionType.HTTP, "POST http://8.8.8.8/api");
        Map<String, String> context = new LinkedHashMap<>();
        context.put("item", "sword");
        AjaxResult r = service.executeHttp(client, a, context);

        assertEquals(AjaxResult.SUCCESS, r.getCode());
        assertTrue(r.getData() instanceof Map);
        assertEquals(Boolean.TRUE, ((Map<String, Object>) r.getData()).get("blocked"));

        ArgumentCaptor<Map> headersCap = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<byte[]> bodyCap = ArgumentCaptor.forClass(byte[].class);
        verify(client).sendHttp(eq("POST"), eq("http://8.8.8.8/api"), headersCap.capture(), bodyCap.capture());
        assertFalse(headersCap.getValue().containsKey("Authorization"));
        assertFalse(headersCap.getValue().containsKey("X-API-Key"));
        assertEquals("application/json; charset=UTF-8", headersCap.getValue().get("Content-Type"));
        String sentJson = new String(bodyCap.getValue(), StandardCharsets.UTF_8);
        assertTrue(sentJson.contains("sword"));
    }

    @Test
    public void executeHttpMapsUpstream401To502() {
        HttpClientApi client = mock(HttpClientApi.class);
        when(client.sendHttp(eq("GET"), eq("http://8.8.8.8/api"), anyMap(), nullable(byte[].class)))
                .thenReturn(new HttpResponse(401, new LinkedHashMap<String, String>(),
                        "Unauthorized".getBytes(StandardCharsets.UTF_8)));
        PanelAction a = action(PanelAction.ActionType.HTTP, "http://8.8.8.8/api");
        AjaxResult r = service.executeHttp(client, a, Collections.<String, String>emptyMap());
        assertEquals(502, r.getCode());
    }

    @Test
    public void executeInternalPassesCredentialHeadersAndReturnsInnerResult() {
        HttpClientApi client = mock(HttpClientApi.class);
        when(client.getApiPrefix()).thenReturn("/api");
        AjaxResult inner = AjaxResult.error(403, "内层权限不足");
        when(client.callLocalApi(eq("POST"), eq("/api/plugins/CustomPanel/panel/record/save"), anyMap(),
                nullable(byte[].class))).thenReturn(inner);

        List<ApiInfo> endpoints = Collections.singletonList(api("POST", "/api/plugins/CustomPanel/panel/record/save"));
        CredentialPresentation cred = new CredentialPresentation(null, "tok-123", null, null, null);
        PanelAction a = action(PanelAction.ActionType.INTERNAL, "INTERNAL: POST /panel/record/save");
        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("k", "v1");

        AjaxResult out = service.executeInternal(client, endpoints, "CustomPanel", a, ctx, cred);
        assertSame(inner, out);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> headersCap = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<byte[]> bodyCap = ArgumentCaptor.forClass(byte[].class);
        verify(client).callLocalApi(eq("POST"), eq("/api/plugins/CustomPanel/panel/record/save"),
                headersCap.capture(), bodyCap.capture());
        assertEquals("Bearer tok-123", headersCap.getValue().get("Authorization"));
        assertTrue(new String(bodyCap.getValue(), StandardCharsets.UTF_8).contains("v1"));
    }

    @Test
    public void executeInternalReturns404WhenRouteMissing() {
        HttpClientApi client = mock(HttpClientApi.class);
        when(client.getApiPrefix()).thenReturn("/api");
        PanelAction a = action(PanelAction.ActionType.INTERNAL, "/panel/ghost");
        AjaxResult r = service.executeInternal(client, new ArrayList<ApiInfo>(), "CustomPanel", a,
                Collections.<String, String>emptyMap(), null);
        assertEquals(404, r.getCode());
        verify(client, never()).callLocalApi(anyString(), anyString(), anyMap(), nullable(byte[].class));
    }

    @Test
    public void removeRejectsReferencedActionsAtomicallyAndDeletesUnreferenced() {
        PanelEvent ref = new PanelEvent();
        ref.setEventId(1L);
        ref.setActionId(5L);

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.select(PanelEvent.class)).thenReturn(Collections.singletonList(ref));
            AjaxResult blocked = service.remove("5,6", null);
            assertEquals(AjaxResult.ERROR, blocked.getCode());
            data.verify(() -> DATA.deleteById(eq(PanelAction.class), org.mockito.ArgumentMatchers.anyLong()), never());
        }

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.select(PanelEvent.class)).thenReturn(Collections.<PanelEvent>emptyList());
            AjaxResult ok = service.remove("5,6", null);
            assertEquals(AjaxResult.SUCCESS, ok.getCode());
            assertEquals("删除成功", ok.getMsg());
            assertNull(ok.getData());
            data.verify(() -> DATA.deleteById(PanelAction.class, 5L), org.mockito.Mockito.times(1));
            data.verify(() -> DATA.deleteById(PanelAction.class, 6L), org.mockito.Mockito.times(1));
        }
    }

    @Test
    public void typesReturnsThreeActionTypes() {
        AjaxResult r = service.types();
        assertEquals(AjaxResult.SUCCESS, r.getCode());
        List<?> options = (List<?>) r.getData();
        assertEquals(3, options.size());
    }

    private static InetAddress ip(int a, int b, int c, int d) throws Exception {
        return InetAddress.getByAddress(new byte[]{(byte) a, (byte) b, (byte) c, (byte) d});
    }

    private static ApiInfo api(String method, String path) {
        return new ApiInfo(method, path, "name", "perm", "Handler", "CustomPanel");
    }

    private static PanelAction action(String type, String target) {
        PanelAction a = new PanelAction();
        a.setActionId(1L);
        a.setPageId(1L);
        a.setActionKey("test");
        a.setActionName("测试");
        a.setActionType(type);
        a.setActionTarget(target);
        return a;
    }
}
