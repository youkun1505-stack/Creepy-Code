package com.creepycode.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.creepycode.admin.dto.AdminPriceForm;
import com.creepycode.admin.service.AdminPriceService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 料金ダッシュボード（P-24）の追加・変更の守りと入力の確かめのテスト（基本設計書 8-1）。
 * 管理者だけが追加・変更できること、入力に誤りがあるときは保存しないこと、
 * 削除済み・存在しないIDは保存せず一覧に戻すことを確かめる。DB は使わない。
 */
@WebMvcTest(AdminPriceController.class)
@Import(SecurityConfig.class)
class AdminPriceFormControllerTest {

    private static final String URL_LIST = "/admin/prices";
    private static final String URL_NEW = "/admin/prices/new";
    private static final String URL_EDIT_FORM = "/admin/prices/1/edit";
    private static final String URL_UPDATE = "/admin/prices/1";
    private static final String URL_UPDATE_MISSING = "/admin/prices/99";
    private static final String URL_DELETE = "/admin/prices/1/delete";
    private static final String URL_DELETE_MISSING = "/admin/prices/99/delete";

    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    // 保存は Service から行う。ここでは DB を使わないので、偽物にする
    @MockitoBean
    private AdminPriceService adminPriceService;

    // SecurityConfig の認証の部品が使う。ここでは DB を使わないので、差し替えておく
    @MockitoBean
    private UserDetailsService userDetailsService;

    // ---- 追加 ----

    @Test
    void 管理者は追加の画面を開ける() throws Exception {
        mockMvc.perform(get(URL_NEW).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/price-form"))
                .andExpect(content().string(containsString("料金アイテムの追加")));
    }

    @Test
    void 管理者は入力が正しければ追加できる() throws Exception {
        mockMvc.perform(post(URL_LIST).with(user(ADMIN)).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "150000")
                        .param("variable", "false")
                        .param("description", "説明のテスト文"))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("追加しました")));

        ArgumentCaptor<AdminPriceForm> captor = ArgumentCaptor.forClass(AdminPriceForm.class);
        verify(adminPriceService).create(captor.capture());
        AdminPriceForm saved = captor.getValue();
        assertThat(saved.getItemName()).isEqualTo("テスト用の衣装");
        assertThat(saved.getCategory()).isEqualTo("衣装");
        assertThat(saved.getBasePrice()).isEqualTo(150000);
        assertThat(saved.isVariable()).isFalse();
        assertThat(saved.getDescription()).isEqualTo("説明のテスト文");
    }

    @Test
    void アイテム名が空のときは保存せず_エラーを出す() throws Exception {
        assertNotSavedOnCreate("itemName", "", "アイテム名を入力してください");
    }

    @Test
    void アイテム名が全角の空白だけのときは保存せず_エラーを出す() throws Exception {
        assertNotSavedOnCreate("itemName", "　　", "アイテム名を入力してください");
    }

    @Test
    void カテゴリが空のときは保存せず_エラーを出す() throws Exception {
        assertNotSavedOnCreate("category", "", "カテゴリを入力してください");
    }

    @Test
    void 基本価格が空のときは保存せず_エラーを出す() throws Exception {
        assertNotSavedOnCreate("basePrice", "", "基本価格を入力してください");
    }

    @Test
    void 基本価格が負の数のときは保存せず_エラーを出す() throws Exception {
        assertNotSavedOnCreate("basePrice", "-1", "基本価格は0以上の数で入力してください");
    }

    @Test
    void 基本価格が上限を超えるときは保存せず_日本語のエラーを出す() throws Exception {
        assertNotSavedOnCreate("basePrice", "100000000", "基本価格は99,999,999円以下で入力してください");
    }

    @Test
    void 基本価格が数字でないときは保存せず_日本語のエラーを出す() throws Exception {
        assertTypeMismatchOnCreate("abc");
    }

    @Test
    void 基本価格が整数の範囲を超えるときは保存せず_日本語のエラーを出す() throws Exception {
        assertTypeMismatchOnCreate("99999999999");
    }

    @Test
    void 変更で基本価格が数字でない_整数を超えるときは保存せず_日本語のエラーを出す() throws Exception {
        for (String value : new String[] {"abc", "99999999999"}) {
            mockMvc.perform(post(URL_UPDATE).with(user(ADMIN)).with(csrf())
                            .param("itemName", "テスト用の衣装")
                            .param("category", "衣装")
                            .param("basePrice", value)
                            .param("variable", "false"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("admin/price-form"))
                    .andExpect(content().string(containsString("基本価格は0以上の整数で入力してください")))
                    .andExpect(content().string(not(containsString("Failed to convert"))));
        }
        verify(adminPriceService, never()).update(anyLong(), any());
    }

    // ---- 変更 ----

    @Test
    void 管理者は変更の画面を開くと_今の値が入って出る() throws Exception {
        when(adminPriceService.findActiveForEdit(1L)).thenReturn(Optional.of(existingForm()));

        mockMvc.perform(get(URL_EDIT_FORM).with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/price-form"))
                .andExpect(content().string(containsString("料金アイテムの変更")))
                .andExpect(content().string(containsString("value=\"テスト用の衣装\"")))
                .andExpect(content().string(containsString("value=\"150000\"")));
    }

    @Test
    void 変更の画面で_無い_削除済みのIDを開くと_一覧に戻ってその旨が出る() throws Exception {
        when(adminPriceService.findActiveForEdit(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get(URL_UPDATE_MISSING + "/edit").with(user(ADMIN)))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("変更は保存していません")));
    }

    @Test
    void 管理者は入力が正しければ変更できる() throws Exception {
        when(adminPriceService.update(eq(1L), any())).thenReturn(true);

        mockMvc.perform(post(URL_UPDATE).with(user(ADMIN)).with(csrf())
                        .param("itemName", "変更後の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "160000")
                        .param("variable", "true")
                        .param("description", ""))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("変更しました")));

        ArgumentCaptor<AdminPriceForm> captor = ArgumentCaptor.forClass(AdminPriceForm.class);
        verify(adminPriceService).update(eq(1L), captor.capture());
        assertThat(captor.getValue().getItemName()).isEqualTo("変更後の衣装");
        assertThat(captor.getValue().getBasePrice()).isEqualTo(160000);
        assertThat(captor.getValue().isVariable()).isTrue();
    }

    @Test
    void 変更で入力に誤りがあるときは保存せず_エラーを出す() throws Exception {
        mockMvc.perform(post(URL_UPDATE).with(user(ADMIN)).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "-5")
                        .param("variable", "false"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/price-form"))
                .andExpect(content().string(containsString("基本価格は0以上の数で入力してください")));

        verify(adminPriceService, never()).update(anyLong(), any());
    }

    @Test
    void 削除済み_存在しないIDの変更は保存せず_一覧に戻してその旨を出す() throws Exception {
        when(adminPriceService.update(eq(99L), any())).thenReturn(false);

        mockMvc.perform(post(URL_UPDATE_MISSING).with(user(ADMIN)).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "150000")
                        .param("variable", "false"))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("変更は保存していません")));
    }

    // ---- 管理者以外・未ログイン ----

    @Test
    void 顧客とプランナーは追加も変更もできず_保存も呼ばれない() throws Exception {
        for (LoginUser notAdmin : new LoginUser[] {CUSTOMER, PLANNER}) {
            mockMvc.perform(get(URL_NEW).with(user(notAdmin)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(postCreate(notAdmin))
                    .andExpect(status().isForbidden());
            mockMvc.perform(postUpdate(notAdmin))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(adminPriceService);
    }

    @Test
    void ログインしていない人の追加と変更は_ログイン画面へ送られ_保存も呼ばれない() throws Exception {
        mockMvc.perform(post(URL_LIST).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "150000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(post(URL_UPDATE).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", "150000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verifyNoInteractions(adminPriceService);
    }

    // ---- 削除 ----

    @Test
    void 管理者は削除のPOSTで削除でき_一覧に戻ってその旨が出る() throws Exception {
        when(adminPriceService.delete(1L)).thenReturn(true);

        mockMvc.perform(post(URL_DELETE).with(user(ADMIN)).with(csrf()))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("削除しました")));

        verify(adminPriceService).delete(1L);
    }

    @Test
    void 削除済み_存在しないIDの削除は_何も変えず_一覧に戻してその旨を出す() throws Exception {
        when(adminPriceService.delete(99L)).thenReturn(false);

        mockMvc.perform(post(URL_DELETE_MISSING).with(user(ADMIN)).with(csrf()))
                .andExpect(redirectedUrl(URL_LIST))
                .andExpect(flash().attribute("flashMessage", containsString("何も変えていません")));
    }

    @Test
    void 削除はGETでは行われず_管理者でも削除の処理は呼ばれない() throws Exception {
        mockMvc.perform(get(URL_DELETE).with(user(ADMIN)))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(adminPriceService);
    }

    @Test
    void 顧客とプランナーは削除のPOSTで403になり_削除の処理も呼ばれない() throws Exception {
        for (LoginUser notAdmin : new LoginUser[] {CUSTOMER, PLANNER}) {
            mockMvc.perform(post(URL_DELETE).with(user(notAdmin)).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(adminPriceService);
    }

    @Test
    void ログインしていない人の削除のPOSTは_ログイン画面へ送られ_削除の処理も呼ばれない() throws Exception {
        mockMvc.perform(post(URL_DELETE).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verifyNoInteractions(adminPriceService);
    }

    // ---- 補助 ----

    /** 追加の入力を1つだけ誤った値にして送り、画面にエラーが出て、保存が呼ばれないことを確かめる。 */
    private void assertNotSavedOnCreate(String field, String value, String message) throws Exception {
        // 同じ項目を2回 param すると先頭の値が使われてしまうため、誤った項目だけ差し替えて送る
        String itemName = "itemName".equals(field) ? value : "テスト用の衣装";
        String category = "category".equals(field) ? value : "衣装";
        String basePrice = "basePrice".equals(field) ? value : "150000";
        MockHttpServletRequestBuilder request = post(URL_LIST).with(user(ADMIN)).with(csrf())
                .param("itemName", itemName)
                .param("category", category)
                .param("basePrice", basePrice)
                .param("variable", "false");
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(view().name("admin/price-form"))
                .andExpect(content().string(containsString(message)));

        verify(adminPriceService, never()).create(any());
    }

    private void assertTypeMismatchOnCreate(String value) throws Exception {
        mockMvc.perform(post(URL_LIST).with(user(ADMIN)).with(csrf())
                        .param("itemName", "テスト用の衣装")
                        .param("category", "衣装")
                        .param("basePrice", value)
                        .param("variable", "false"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/price-form"))
                .andExpect(content().string(containsString("基本価格は0以上の整数で入力してください")))
                .andExpect(content().string(not(containsString("Failed to convert"))));
        verify(adminPriceService, never()).create(any());
    }

    private MockHttpServletRequestBuilder postCreate(LoginUser loginUser) {
        return post(URL_LIST).with(user(loginUser)).with(csrf())
                .param("itemName", "テスト用の衣装")
                .param("category", "衣装")
                .param("basePrice", "150000")
                .param("variable", "false");
    }

    private MockHttpServletRequestBuilder postUpdate(LoginUser loginUser) {
        return post(URL_UPDATE).with(user(loginUser)).with(csrf())
                .param("itemName", "変更後の衣装")
                .param("category", "衣装")
                .param("basePrice", "160000")
                .param("variable", "false");
    }

    private AdminPriceForm existingForm() {
        AdminPriceForm form = new AdminPriceForm();
        form.setItemName("テスト用の衣装");
        form.setCategory("衣装");
        form.setBasePrice(150000);
        form.setVariable(false);
        form.setDescription("説明のテスト文");
        return form;
    }
}
