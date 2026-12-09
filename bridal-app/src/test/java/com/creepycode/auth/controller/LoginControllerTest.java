package com.creepycode.auth.controller;

import static org.hamcrest.Matchers.hasProperty;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.BindingResult;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginService;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * ログイン画面（P-03）の Controller のテスト。DB は使わず、LoginService は偽物にする。
 */
@WebMvcTest(value = LoginController.class, properties = "app.demo-login.enabled=true")
@Import(SecurityConfig.class)
class LoginControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginService loginService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        when(loginService.homeUrl(UserRole.CUSTOMER)).thenReturn("/");
        when(loginService.homeUrl(UserRole.PLANNER)).thenReturn("/planner/dashboard");
        when(loginService.homeUrl(UserRole.ADMIN)).thenReturn("/admin/dashboard");
    }

    @Test
    void 顧客がログインすると_ログイン状態にしてハブへ進める() throws Exception {
        LoginUser customer = new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
        when(loginService.authenticate("customer@example.com", "Password1")).thenReturn(Optional.of(customer));

        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "customer@example.com").param("password", "Password1"))
                .andExpect(redirectedUrl("/"));

        verify(loginService).startSession(eq(customer), any(), any());
    }

    @Test
    void プランナーと管理者は_それぞれの画面へ進める() throws Exception {
        when(loginService.authenticate("planner@example.com", "Password1")).thenReturn(Optional.of(
                new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER)));
        when(loginService.authenticate("admin@example.com", "Password1")).thenReturn(Optional.of(
                new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN)));

        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "planner@example.com").param("password", "Password1"))
                .andExpect(redirectedUrl("/planner/dashboard"));
        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "admin@example.com").param("password", "Password1"))
                .andExpect(redirectedUrl("/admin/dashboard"));
    }

    @Test
    void 合わないときは_同じ画面に共通のメッセージを出し_パスワードを空にする() throws Exception {
        when(loginService.authenticate(anyString(), anyString())).thenReturn(Optional.empty());

        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "customer@example.com").param("password", "wrong-pass1"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasErrors("loginForm"))
                // 項目ごとのエラーは出さず、共通のメッセージ（failed）だけにする＝どちらが違うかを教えない
                .andExpect(model().attributeErrorCount("loginForm", 1))
                .andExpect(result -> {
                    BindingResult errors = (BindingResult) result.getModelAndView().getModel()
                            .get(BindingResult.MODEL_KEY_PREFIX + "loginForm");
                    assertEquals("failed", errors.getGlobalError().getCode());
                    assertFalse(errors.hasFieldErrors());
                })
                .andExpect(model().attribute("loginForm",
                        hasProperty("password", is(""))))
                .andExpect(model().attribute("loginForm",
                        hasProperty("email", is("customer@example.com"))));

        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void ログイン中に別の人としてログインしようとしても_受け付けない() throws Exception {
        LoginUser current = new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);

        mockMvc.perform(post("/auth/login").with(user(current)).with(csrf())
                .param("email", "planner@example.com").param("password", "Password1"))
                .andExpect(redirectedUrl("/"));

        verify(loginService, never()).authenticate(anyString(), anyString());
    }

    @Test
    void 未入力のときは_項目ごとのエラーを出し_確かめに行かない() throws Exception {
        mockMvc.perform(post("/auth/login").with(csrf()).param("email", "").param("password", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasFieldErrors("loginForm", "email", "password"));

        verify(loginService, never()).authenticate(anyString(), anyString());
    }

    @Test
    void パスワードが72文字を超えるときは_認証処理へ渡さない() throws Exception {
        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "customer@example.com").param("password", "a1".repeat(36) + "b"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasFieldErrors("loginForm", "password"));

        verify(loginService, never()).authenticate(anyString(), anyString());
    }

    @Test
    void UTF8で72バイトを超えるパスワードは_認証処理へ渡さない() throws Exception {
        mockMvc.perform(post("/auth/login").with(csrf())
                .param("email", "customer@example.com").param("password", "あ".repeat(25)))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasFieldErrors("loginForm", "password"));

        verify(loginService, never()).authenticate(anyString(), anyString());
    }

    @Test
    void 登録案内をログイン画面に表示する() throws Exception {
        mockMvc.perform(get("/auth/login").flashAttr("flashMessage", "登録を受け付けました。ログイン画面をご確認ください。"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "登録を受け付けました。ログイン画面をご確認ください。")));
    }

    @Test
    void 有効時は初期名を表示し_CSRF付きPOSTで入力名の顧客としてログインする() throws Exception {
        LoginUser customer = new LoginUser(1L, "customer@example.com", "hash", "テスト 顧客", UserRole.CUSTOMER);
        when(userDetailsService.loadUserByUsername("customer@example.com")).thenReturn(customer);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/auth/login"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("demoLoginEnabled", true))
                .andExpect(model().attribute("demoLoginForm", hasProperty("name", is("田中太郎"))));

        mockMvc.perform(post("/auth/login/demo").with(csrf()).param("name", "山田花子"))
                .andExpect(redirectedUrl("/"));

        org.mockito.ArgumentCaptor<LoginUser> principal = org.mockito.ArgumentCaptor.forClass(LoginUser.class);
        verify(loginService).startSession(principal.capture(), any(), any());
        assertEquals("山田花子", principal.getValue().getName());
        assertEquals("customer@example.com", principal.getValue().getUsername());
        assertEquals(UserRole.CUSTOMER, principal.getValue().getRole());
    }

    @Test
    void デモログインは_CSRFがないPOSTを拒否する() throws Exception {
        mockMvc.perform(post("/auth/login/demo").param("name", "田中太郎"))
                .andExpect(status().isForbidden());

        verify(userDetailsService, never()).loadUserByUsername(anyString());
        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void デモログインは_空欄と101文字の名前を拒否する() throws Exception {
        mockMvc.perform(post("/auth/login/demo").with(csrf()).param("name", " "))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("demoLoginForm", "name"));
        mockMvc.perform(post("/auth/login/demo").with(csrf()).param("name", "あ".repeat(101)))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("demoLoginForm", "name"));

        verify(userDetailsService, never()).loadUserByUsername(anyString());
        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void テスト用利用者が存在しない場合はログインさせない() throws Exception {
        doThrow(new UsernameNotFoundException("missing"))
                .when(userDetailsService).loadUserByUsername("customer@example.com");

        mockMvc.perform(post("/auth/login/demo").with(csrf()).param("name", "田中太郎"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"));

        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void テスト用利用者がCUSTOMERでない場合はログインさせない() throws Exception {
        when(userDetailsService.loadUserByUsername("customer@example.com")).thenReturn(
                new LoginUser(2L, "customer@example.com", "hash", "別ロール", UserRole.PLANNER));

        mockMvc.perform(post("/auth/login/demo").with(csrf()).param("name", "田中太郎"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"));

        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void 有効時の管理者デモは_パスワードを確かめずにadministratorで管理者画面へ進める() throws Exception {
        LoginUser admin = new LoginUser(3L, "administrator@example.com", "hash", "テスト管理者", UserRole.ADMIN);
        when(userDetailsService.loadUserByUsername("administrator@example.com")).thenReturn(admin);

        mockMvc.perform(get("/auth/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("管理者でログイン（デモ）")));
        mockMvc.perform(post("/auth/login/demo-admin").with(csrf()))
                .andExpect(redirectedUrl("/admin/dashboard"));

        verify(userDetailsService).loadUserByUsername("administrator@example.com");
        verify(userDetailsService, never()).loadUserByUsername("admin@example.com");
        verify(loginService, never()).authenticate(anyString(), anyString());
        verify(loginService).startSession(eq(admin), any(), any());
    }

    @Test
    void 管理者デモは_administratorが無いときadmin_example_comで管理者画面へ進める() throws Exception {
        LoginUser admin = new LoginUser(5L, "admin@example.com", "hash", "テスト管理者", UserRole.ADMIN);
        when(userDetailsService.loadUserByUsername("administrator@example.com"))
                .thenThrow(new UsernameNotFoundException("missing"));
        when(userDetailsService.loadUserByUsername("admin@example.com")).thenReturn(admin);

        mockMvc.perform(post("/auth/login/demo-admin").with(csrf()))
                .andExpect(redirectedUrl("/admin/dashboard"));

        verify(userDetailsService).loadUserByUsername("administrator@example.com");
        verify(userDetailsService).loadUserByUsername("admin@example.com");
        verify(loginService, never()).authenticate(anyString(), anyString());
        verify(loginService).startSession(eq(admin), any(), any());
    }

    @Test
    void 管理者デモは_両方のメールアドレスが無いときは失敗させる() throws Exception {
        when(userDetailsService.loadUserByUsername("administrator@example.com"))
                .thenThrow(new UsernameNotFoundException("missing"));
        when(userDetailsService.loadUserByUsername("admin@example.com"))
                .thenThrow(new UsernameNotFoundException("missing"));

        mockMvc.perform(post("/auth/login/demo-admin").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasErrors("loginForm"));

        verify(loginService, never()).authenticate(anyString(), anyString());
        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void 管理者デモは_ADMIN以外の利用者ではログインさせない() throws Exception {
        when(userDetailsService.loadUserByUsername("administrator@example.com")).thenReturn(
                new LoginUser(4L, "administrator@example.com", "hash", "顧客", UserRole.CUSTOMER));

        mockMvc.perform(post("/auth/login/demo-admin").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasErrors("loginForm"));

        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void 管理者デモは_無効_ロック中_期限切れの管理者ではログインさせない() throws Exception {
        LoginUser disabled = adminMock(false, true, true);
        LoginUser locked = adminMock(true, false, true);
        LoginUser expired = adminMock(true, true, false);
        when(userDetailsService.loadUserByUsername("administrator@example.com"))
                .thenReturn(disabled)
                .thenReturn(locked)
                .thenReturn(expired);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/auth/login/demo-admin").with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("auth/login"))
                    .andExpect(model().attributeHasErrors("loginForm"));
        }

        verify(loginService, never()).startSession(any(), any(), any());
    }

    /** 役割は ADMIN で、有効・ロック・期限の状態だけを指定した利用者（確かめの分岐を試すため）。 */
    private static LoginUser adminMock(boolean enabled, boolean nonLocked, boolean nonExpired) {
        LoginUser admin = mock(LoginUser.class);
        when(admin.getRole()).thenReturn(UserRole.ADMIN);
        when(admin.isEnabled()).thenReturn(enabled);
        when(admin.isAccountNonLocked()).thenReturn(nonLocked);
        when(admin.isAccountNonExpired()).thenReturn(nonExpired);
        return admin;
    }

    @Test
    void 管理者デモはログイン中とCSRFなしのPOSTを拒否する() throws Exception {
        LoginUser current = new LoginUser(1L, "customer@example.com", null, "ログイン中", UserRole.CUSTOMER);

        mockMvc.perform(post("/auth/login/demo-admin").with(user(current)).with(csrf()))
                .andExpect(redirectedUrl("/"));
        mockMvc.perform(post("/auth/login/demo-admin"))
                .andExpect(status().isForbidden());

        verify(userDetailsService, never()).loadUserByUsername(anyString());
        verify(loginService, never()).authenticate(anyString(), anyString());
        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void 有効時のプランナーデモは_テスト用プランナーとしてプランナー画面へ進める() throws Exception {
        LoginUser planner = new LoginUser(2L, "planner@example.com", "hash", "テスト プランナー", UserRole.PLANNER);
        when(userDetailsService.loadUserByUsername("planner@example.com")).thenReturn(planner);

        mockMvc.perform(get("/auth/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("プランナーでログイン（デモ）")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/auth/login/demo-planner")));
        mockMvc.perform(post("/auth/login/demo-planner").with(csrf()))
                .andExpect(redirectedUrl("/planner/dashboard"));

        verify(userDetailsService).loadUserByUsername("planner@example.com");
        verify(loginService).startSession(eq(planner), any(), any());
    }

    @Test
    void プランナーデモは_利用者がいない_プランナーでない_使えない状態のときはログインさせない() throws Exception {
        when(userDetailsService.loadUserByUsername("planner@example.com"))
                .thenThrow(new UsernameNotFoundException("missing"))
                .thenReturn(new LoginUser(3L, "planner@example.com", "hash", "顧客", UserRole.CUSTOMER));

        mockMvc.perform(post("/auth/login/demo-planner").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasErrors("loginForm"));
        mockMvc.perform(post("/auth/login/demo-planner").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(model().attributeHasErrors("loginForm"));

        verify(loginService, never()).startSession(any(), any(), any());
    }

    @Test
    void プランナーデモは_ログイン中とCSRFなしのPOSTを拒否する() throws Exception {
        LoginUser current = new LoginUser(1L, "customer@example.com", null, "ログイン中", UserRole.CUSTOMER);

        mockMvc.perform(post("/auth/login/demo-planner").with(user(current)).with(csrf()))
                .andExpect(redirectedUrl("/"));
        mockMvc.perform(post("/auth/login/demo-planner"))
                .andExpect(status().isForbidden());

        verify(userDetailsService, never()).loadUserByUsername(anyString());
        verify(loginService, never()).startSession(any(), any(), any());
    }
}
