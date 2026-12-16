package com.creepycode.chat.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.chat.dto.AgreementScreen;
import com.creepycode.chat.service.ChatPlanNotFoundException;
import com.creepycode.chat.service.PlanAgreementException;
import com.creepycode.chat.service.PlanAgreementRevisionException;
import com.creepycode.chat.service.PlanAgreementService;
import com.creepycode.chat.service.PlanAlreadyAgreedException;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.plan.dto.PriceRevisionItemDto;
import com.creepycode.plan.dto.PriceRevisionSummaryDto;

/**
 * 「このプランで合意する」の確認画面と合意の送信（PlanAgreementController）のテスト。Issue #124。
 * DB は使わず、Service は偽物にする。
 */
@WebMvcTest(PlanAgreementController.class)
@Import(SecurityConfig.class)
class PlanAgreementControllerTest {

    private static final String PATH = "/chat/agree";
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlanAgreementService planAgreementService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    // ---- 開ける人 ----

    @Test
    void ログインしていないとログイン画面へ送り_何も読まない() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(planAgreementService, never()).findAgreementScreen(any());
    }

    @Test
    void プランナーと管理者は確認画面も合意も使えず_403になる() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(get(PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(post(PATH).with(user(PLANNER)).with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post(PATH).with(user(ADMIN)).with(csrf())).andExpect(status().isForbidden());
        verify(planAgreementService, never()).findAgreementScreen(any());
        verify(planAgreementService, never()).agree(any(), anyBoolean(), any());
    }

    @Test
    void CSRFの値が無い合意の送信は_403で合意しない() throws Exception {
        mockMvc.perform(post(PATH).with(user(CUSTOMER))).andExpect(status().isForbidden());
        verify(planAgreementService, never()).agree(any(), anyBoolean(), any());
    }

    // ---- 確認画面 ----

    @Test
    void 改定が無ければ_確定の説明と合意するボタンを出し_改定の表と同意のチェックは出さない() throws Exception {
        when(planAgreementService.findAgreementScreen(1L)).thenReturn(new AgreementScreen(true, notRevised(), ""));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("chat/agreement"))
                .andExpect(content().string(containsString("合意すると、プランの内容と予定金額が確定します")))
                .andExpect(content().string(containsString("action=\"/chat/agree\"")))
                .andExpect(content().string(containsString(">合意する</button>")))
                .andExpect(content().string(not(containsString("価格改定のお知らせ"))))
                .andExpect(content().string(not(containsString("name=\"revisionConfirmed\""))));
    }

    @Test
    void 改定があれば_旧価格と新価格と差額と合計を並べ_同意のチェックと改定を表す文字を出す() throws Exception {
        when(planAgreementService.findAgreementScreen(1L))
                .thenReturn(new AgreementScreen(true, revised(), "100:10000>12000:2"));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("価格改定のお知らせ")))
                .andExpect(content().string(containsString("ブーケ")))
                .andExpect(content().string(containsString("10,000 円")))
                .andExpect(content().string(containsString("12,000 円")))
                .andExpect(content().string(containsString("+4,000 円")))
                .andExpect(content().string(containsString("24,000 円")))
                .andExpect(content().string(containsString("name=\"revisionConfirmed\"")))
                .andExpect(content().string(containsString("内容を確認し、新しい価格で合意します")))
                .andExpect(content().string(containsString("value=\"100:10000&gt;12000:2\"")));
    }

    @Test
    void 合意できない状態なら_説明だけ出して合意するボタンは出さない() throws Exception {
        when(planAgreementService.findAgreementScreen(1L)).thenReturn(new AgreementScreen(false, null, ""));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("今のプランは、まだ合意できません")))
                .andExpect(content().string(not(containsString("action=\"/chat/agree\""))))
                .andExpect(content().string(not(containsString(">合意する</button>"))));
    }

    @Test
    void 確認画面は_合意済みなら満足度評価へ進め_プランが無ければチャット画面に戻す() throws Exception {
        when(planAgreementService.findAgreementScreen(1L)).thenThrow(new PlanAlreadyAgreedException());
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/evaluation/planner"));

        // 1つ目の偽物が例外を投げるので、when(...) ではなく doThrow で差し替える
        doThrow(new ChatPlanNotFoundException()).when(planAgreementService).findAgreementScreen(1L);
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/chat"))
                .andExpect(flash().attribute("errorMessage", "チャットは、プランができるとご利用いただけます。"));
    }

    // ---- 合意 ----

    @Test
    void 合意できたら_満足度評価へ進む() throws Exception {
        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf())
                        .param("revisionConfirmed", "true")
                        .param("revisionKey", "100:10000>12000:2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/evaluation/planner"));
        verify(planAgreementService).agree(1L, true, "100:10000>12000:2");
    }

    @Test
    void 同意のチェックが無ければ_チェック無しとしてServiceに渡す() throws Exception {
        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf()).param("revisionKey", ""))
                .andExpect(status().is3xxRedirection());
        verify(planAgreementService).agree(1L, false, "");
    }

    @Test
    void 改定を確かめていなければ_理由を付けて確認画面に戻す() throws Exception {
        doThrow(new PlanAgreementRevisionException("価格が変わりました"))
                .when(planAgreementService).agree(anyLong(), anyBoolean(), isNull());

        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(PATH))
                .andExpect(flash().attribute("errorMessage", "価格が変わりました"));
    }

    @Test
    void 確認画面に戻ったときは_理由を画面に出す() throws Exception {
        when(planAgreementService.findAgreementScreen(1L))
                .thenReturn(new AgreementScreen(true, revised(), "100:10000>12000:2"));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)).flashAttr("errorMessage", "価格が変わりました"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("価格が変わりました")));
    }

    @Test
    void 合意できない状態なら_理由を付けてチャット画面に戻す() throws Exception {
        doThrow(new PlanAgreementException("今のプランは、合意できる状態ではありません。"))
                .when(planAgreementService).agree(anyLong(), anyBoolean(), anyString());

        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf()).param("revisionKey", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/chat"))
                .andExpect(flash().attribute("errorMessage", "今のプランは、合意できる状態ではありません。"));
    }

    @Test
    void すでに合意済みなら_満足度評価へ進める() throws Exception {
        doThrow(new PlanAlreadyAgreedException())
                .when(planAgreementService).agree(anyLong(), anyBoolean(), anyString());

        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf()).param("revisionKey", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/evaluation/planner"));
    }

    @Test
    void プランが無ければ_チャット画面に戻して説明を出す() throws Exception {
        doThrow(new ChatPlanNotFoundException())
                .when(planAgreementService).agree(anyLong(), anyBoolean(), anyString());

        mockMvc.perform(post(PATH).with(user(CUSTOMER)).with(csrf()).param("revisionKey", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/chat"))
                .andExpect(flash().attribute("errorMessage", "チャットは、プランができるとご利用いただけます。"));
    }

    private static PriceRevisionSummaryDto revised() {
        return new PriceRevisionSummaryDto(10L, false, List.of(
                new PriceRevisionItemDto(100L, 1L, "ブーケ", "装飾", 2, 10000, 12000, false)));
    }

    private static PriceRevisionSummaryDto notRevised() {
        return new PriceRevisionSummaryDto(10L, false, List.of(
                new PriceRevisionItemDto(100L, 1L, "ブーケ", "装飾", 2, 10000, 10000, false)));
    }
}
