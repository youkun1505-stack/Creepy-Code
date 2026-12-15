package com.creepycode.admin.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.admin.dto.AdminMemberDetail;
import com.creepycode.admin.dto.AdminMemberEditForm;
import com.creepycode.admin.dto.AdminMemberListItem;
import com.creepycode.admin.dto.AdminMemberPlanRow;
import com.creepycode.admin.service.AdminMemberService;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;

/**
 * 会員情報管理（P-19）の一覧と検索の守りと表示のテスト（基本設計書 8-1）。
 * 管理者だけが開けること、顧客・プランナーは開けないこと、ログインしていない人はログイン画面へ送られることを確かめる。DB は使わない。
 */
@WebMvcTest(AdminMemberController.class)
@Import(SecurityConfig.class)
class AdminMemberControllerTest {

    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    // 一覧は Service から取る。ここでは DB を使わないので、偽物を返す
    @MockitoBean
    private AdminMemberService adminMemberService;

    // SecurityConfig の認証の部品が使う。ここでは DB を使わないので、差し替えておく
    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void 会員の偽物を用意する() {
        when(adminMemberService.searchMembers(any()))
                .thenReturn(List.of(new AdminMemberListItem(5L, "山田 花子", "hanako@example.com", "2026/11/05")));
    }

    @Test
    void 管理者は会員情報管理を開ける() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/members"))
                .andExpect(content().string(containsString("会員情報管理")));
    }

    @Test
    void 顧客とプランナーは会員情報管理を開けない() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/members").with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(get("/admin/members"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void 一覧に会員の氏名_メール_登録日と_詳細へのリンクが出る() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("hanako@example.com")))
                .andExpect(content().string(containsString("2026/11/05")))
                .andExpect(content().string(containsString("href=\"/admin/members/5\"")));
    }

    @Test
    void キーワードは_Serviceに渡り_入力欄にも残る() throws Exception {
        mockMvc.perform(get("/admin/members").param("keyword", "花子").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("keyword", "花子"))
                .andExpect(content().string(containsString("value=\"花子\"")));
        verify(adminMemberService).searchMembers(eq("花子"));
    }

    @Test
    void キーワードが無いときは_空の文字で_全員を_Serviceに頼む() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("keyword", ""));
        verify(adminMemberService).searchMembers(null);
    }

    @Test
    void 該当する会員がいないときは_該当する会員はいませんと出る() throws Exception {
        when(adminMemberService.searchMembers(any())).thenReturn(List.of());

        mockMvc.perform(get("/admin/members").param("keyword", "存在しない").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("該当する会員はいません")));
    }

    @Test
    void 会員がいるときは_該当する会員はいませんを出さない() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("該当する会員はいません"))));
    }

    @Test
    void 詳細は_管理者だけが開ける() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(detailWithPlan()));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/member-detail"));
        mockMvc.perform(get("/admin/members/5").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/members/5").with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void 詳細で_ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(get("/admin/members/5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void 詳細に_基本情報_プランの状態_担当プランナーが出て_変更の入口も出る() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(detailWithPlan()));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("山田 花子")))
                .andExpect(content().string(containsString("hanako@example.com")))
                .andExpect(content().string(containsString("2026/11/05")))
                .andExpect(content().string(containsString("2026/11/20")))
                .andExpect(content().string(containsString("担当プランナーが準備中")))
                .andExpect(content().string(containsString("山本 太郎")))
                .andExpect(content().string(containsString("href=\"/admin/members/5/edit\"")))
                .andExpect(content().string(not(containsString("プランはまだありません"))));
    }

    @Test
    void 詳細のプラン一覧に_プラン番号_状態_担当_更新日時と_プラン詳細へのリンクが出る() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(detailWithPlan()));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランの一覧")))
                .andExpect(content().string(containsString("<td>7</td>")))
                .andExpect(content().string(containsString("2026/11/20 08:00")))
                .andExpect(content().string(containsString("href=\"/admin/plans/7\"")))
                .andExpect(content().string(containsString("プランの詳細を見る")));
    }

    @Test
    void 詳細で_プランが無いときは_プランはまだありませんと出る() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(
                new AdminMemberDetail(5L, "山田 花子", "hanako@example.com", "2026/11/05", "-", false, "", "", List.of())));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランはまだありません")));
    }

    @Test
    void 詳細で_該当する会員がいないときは_一覧へ戻して_その旨を出す() throws Exception {
        when(adminMemberService.findDetail(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/members/99").with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members"))
                .andExpect(flash().attribute("flashMessage", "その会員は見つかりませんでした。"));
    }

    @Test
    void 変更画面は_管理者だけが開け_今の氏名とメールが入る() throws Exception {
        when(adminMemberService.findEditForm(5L)).thenReturn(Optional.of(editForm()));

        mockMvc.perform(get("/admin/members/5/edit").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/member-edit"))
                .andExpect(content().string(containsString("value=\"山田 花子\"")))
                .andExpect(content().string(containsString("value=\"hanako@example.com\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
        mockMvc.perform(get("/admin/members/5/edit").with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/members/5/edit").with(user(PLANNER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void 変更画面で_ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(get("/admin/members/5/edit"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void 変更画面で_対象がいないときは_一覧へ戻して_その旨を出す() throws Exception {
        when(adminMemberService.findEditForm(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/members/99/edit").with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members"))
                .andExpect(flash().attribute("flashMessage", "その会員は見つかりませんでした。"));
    }

    @Test
    void 保存できたら_詳細へ戻り_変更しましたと出す() throws Exception {
        when(adminMemberService.updateMember(eq(5L), any())).thenReturn(AdminMemberService.UpdateResult.SAVED);

        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(ADMIN))
                        .param("name", "山田 次郎").param("email", "jiro@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members/5"))
                .andExpect(flash().attribute("flashMessage", "変更しました"));
        verify(adminMemberService).updateMember(eq(5L), any());
    }

    @Test
    void 詳細は_変更しましたの知らせを出す() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(detailWithPlan()));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)).flashAttr("flashMessage", "変更しました"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("変更しました")));
    }

    @Test
    void 保存は_管理者だけができ_顧客とプランナーは403になる() throws Exception {
        when(adminMemberService.updateMember(eq(5L), any())).thenReturn(AdminMemberService.UpdateResult.SAVED);

        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(CUSTOMER))
                        .param("name", "山田 次郎").param("email", "jiro@example.com"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(PLANNER))
                        .param("name", "山田 次郎").param("email", "jiro@example.com"))
                .andExpect(status().isForbidden());
        verify(adminMemberService, never()).updateMember(any(), any());
    }

    @Test
    void 保存で_csrfが無いと403になり_ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(post("/admin/members/5/edit").with(user(ADMIN))
                        .param("name", "山田 次郎").param("email", "jiro@example.com"))
                .andExpect(status().isForbidden());
        // 未ログインの確認なので csrf は付ける（csrf が無いと、ログイン画面へ送る前に 403 になるため）
        mockMvc.perform(post("/admin/members/5/edit").with(csrf())
                        .param("name", "山田 次郎").param("email", "jiro@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(adminMemberService, never()).updateMember(any(), any());
    }

    @Test
    void 氏名が空のときは_保存せず_入力画面へ戻して理由を出す() throws Exception {
        when(adminMemberService.findEditForm(5L)).thenReturn(Optional.of(editForm()));

        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(ADMIN))
                        .param("name", "").param("email", "jiro@example.com"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/member-edit"))
                .andExpect(content().string(containsString("氏名を入力してください")));
        verify(adminMemberService, never()).updateMember(any(), any());
    }

    @Test
    void メールの形が正しくないときは_保存せず_入力画面へ戻して理由を出す() throws Exception {
        when(adminMemberService.findEditForm(5L)).thenReturn(Optional.of(editForm()));

        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(ADMIN))
                        .param("name", "山田 次郎").param("email", "not-an-email"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/member-edit"))
                .andExpect(content().string(containsString("メールアドレスの形で入力してください")));
        verify(adminMemberService, never()).updateMember(any(), any());
    }

    @Test
    void ほかの会員と同じメールのときは_保存せず_入力画面へ戻して理由を出す() throws Exception {
        when(adminMemberService.findEditForm(5L)).thenReturn(Optional.of(editForm()));
        when(adminMemberService.updateMember(eq(5L), any())).thenReturn(AdminMemberService.UpdateResult.EMAIL_TAKEN);

        mockMvc.perform(post("/admin/members/5/edit").with(csrf()).with(user(ADMIN))
                        .param("name", "山田 次郎").param("email", "taro@example.com"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/member-edit"))
                .andExpect(content().string(containsString("このメールアドレスは、ほかの会員がすでに使っています")));
    }

    @Test
    void 保存のときに対象がいなければ_一覧へ戻して_その旨を出す() throws Exception {
        when(adminMemberService.findEditForm(99L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/admin/members/99/edit").with(csrf()).with(user(ADMIN))
                        .param("name", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members"))
                .andExpect(flash().attribute("flashMessage", "その会員は見つかりませんでした。"));
        verify(adminMemberService, never()).updateMember(any(), any());
    }

    @Test
    void 管理者が削除すると_一覧へ戻り_削除しましたと出る() throws Exception {
        when(adminMemberService.deleteMember(5L)).thenReturn(true);

        mockMvc.perform(post("/admin/members/5/delete").with(csrf()).with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members"))
                .andExpect(flash().attribute("flashMessage", "削除しました"));
        verify(adminMemberService).deleteMember(5L);
    }

    @Test
    void 削除の知らせは_一覧の画面に出る() throws Exception {
        mockMvc.perform(get("/admin/members").with(user(ADMIN)).flashAttr("flashMessage", "削除しました"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("admin-members__notice")))
                .andExpect(content().string(containsString("削除しました")));
    }

    @Test
    void 削除は_顧客とプランナーは403になり_Serviceを呼ばない() throws Exception {
        mockMvc.perform(post("/admin/members/5/delete").with(csrf()).with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/members/5/delete").with(csrf()).with(user(PLANNER)))
                .andExpect(status().isForbidden());
        verify(adminMemberService, never()).deleteMember(any());
    }

    @Test
    void 削除で_csrfが無いと403になり_Serviceを呼ばない() throws Exception {
        mockMvc.perform(post("/admin/members/5/delete").with(user(ADMIN)))
                .andExpect(status().isForbidden());
        verify(adminMemberService, never()).deleteMember(any());
    }

    @Test
    void 削除で_ログインしていない人は_ログイン画面へ送られる() throws Exception {
        mockMvc.perform(post("/admin/members/5/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(adminMemberService, never()).deleteMember(any());
    }

    @Test
    void 削除できない対象のときは_削除せず_一覧へ戻して_その旨を出す() throws Exception {
        when(adminMemberService.deleteMember(99L)).thenReturn(false);

        mockMvc.perform(post("/admin/members/99/delete").with(csrf()).with(user(ADMIN)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/members"))
                .andExpect(flash().attribute("flashMessage", "その会員は見つかりませんでした。"));
    }

    @Test
    void 詳細に_削除のフォームが出て_今は押せないという説明は出ない() throws Exception {
        when(adminMemberService.findDetail(5L)).thenReturn(Optional.of(detailWithPlan()));

        mockMvc.perform(get("/admin/members/5").with(user(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/admin/members/5/delete\"")))
                .andExpect(content().string(containsString("method=\"post\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("data-confirm=")))
                .andExpect(content().string(not(containsString("今は押せません"))))
                .andExpect(content().string(containsString("/js/admin.js")));
    }

    private AdminMemberEditForm editForm() {
        AdminMemberEditForm form = new AdminMemberEditForm();
        form.setName("山田 花子");
        form.setEmail("hanako@example.com");
        return form;
    }

    private AdminMemberDetail detailWithPlan() {
        return new AdminMemberDetail(5L, "山田 花子", "hanako@example.com", "2026/11/05", "2026/11/20",
                true, "担当プランナーが準備中", "山本 太郎",
                List.of(new AdminMemberPlanRow(7L, "担当プランナーが準備中", "山本 太郎", "2026/11/20 08:00")));
    }
}
