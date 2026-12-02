package com.creepycode.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminPriceForm;
import com.creepycode.admin.service.AdminPriceService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 料金の改定の件数（影響を受ける未合意プラン）を、変更の保存のあとに出すかどうかのテスト。
 * 基本価格が実際に変わったときだけ件数を出し、追加や価格以外の変更では出さないことを確かめる。
 * 件数の数え方は PriceRevisionRepository の中の SQL で、DB は使わないのでここでは偽物にする。
 */
@WebMvcTest(AdminPriceController.class)
@Import(SecurityConfig.class)
class AdminPriceRevisionControllerTest {

    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final String URL_UPDATE = "/admin/prices/1";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminPriceService adminPriceService;

    // SecurityConfig の認証の部品が使う。ここでは DB を使わないので、差し替えておく
    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void 変更前の値を用意する() {
        // 変更前の基本価格は 150000 円
        when(adminPriceService.findActiveForEdit(1L)).thenReturn(Optional.of(existingForm(150000)));
        when(adminPriceService.update(eq(1L), any())).thenReturn(true);
    }

    @Test
    void 基本価格が変わって保存したときは_影響を受ける未合意プランの件数を出す() throws Exception {
        when(adminPriceService.countAffectedPlans(1L, 160000)).thenReturn(2L);

        mockMvc.perform(postUpdate(160000))
                .andExpect(redirectedUrl("/admin/prices"))
                .andExpect(flash().attribute("affectedPlanCount", 2L));
    }

    @Test
    void 基本価格が変わって_件数が0のときも_0件と出す() throws Exception {
        when(adminPriceService.countAffectedPlans(1L, 160000)).thenReturn(0L);

        mockMvc.perform(postUpdate(160000))
                .andExpect(redirectedUrl("/admin/prices"))
                .andExpect(flash().attribute("affectedPlanCount", 0L));
    }

    @Test
    void 基本価格が変わらない変更では_件数を数えず_件数も出さない() throws Exception {
        mockMvc.perform(postUpdate(150000))
                .andExpect(redirectedUrl("/admin/prices"))
                .andExpect(result -> assertThat(result.getFlashMap().containsKey("affectedPlanCount")).isFalse());

        verify(adminPriceService, never()).countAffectedPlans(eq(1L), any(int.class));
    }

    @Test
    void 変更の前にアイテムが無いときは_件数を出さない() throws Exception {
        when(adminPriceService.findActiveForEdit(1L)).thenReturn(Optional.empty());

        mockMvc.perform(postUpdate(160000))
                .andExpect(redirectedUrl("/admin/prices"))
                .andExpect(result -> assertThat(result.getFlashMap().containsKey("affectedPlanCount")).isFalse());

        verify(adminPriceService, never()).countAffectedPlans(eq(1L), any(int.class));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postUpdate(int basePrice) {
        return post(URL_UPDATE).with(user(ADMIN)).with(csrf())
                .param("itemName", "テスト用の衣装")
                .param("category", "衣装")
                .param("basePrice", String.valueOf(basePrice))
                .param("variable", "false")
                .param("description", "説明のテスト文");
    }

    private AdminPriceForm existingForm(int basePrice) {
        AdminPriceForm form = new AdminPriceForm();
        form.setItemName("テスト用の衣装");
        form.setCategory("衣装");
        form.setBasePrice(basePrice);
        form.setVariable(false);
        form.setDescription("説明のテスト文");
        return form;
    }
}
