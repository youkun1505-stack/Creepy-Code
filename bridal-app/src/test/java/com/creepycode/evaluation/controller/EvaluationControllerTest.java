package com.creepycode.evaluation.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.evaluation.dto.EvaluationTarget;
import com.creepycode.evaluation.dto.LatestPlannerEvaluation;
import com.creepycode.evaluation.service.EvaluationConflictException;
import com.creepycode.evaluation.service.EvaluationInputException;
import com.creepycode.evaluation.service.EvaluationNotAvailableException;
import com.creepycode.evaluation.service.EvaluationService;

/**
 * 満足度評価の画面（P-21・P-22）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(EvaluationController.class)
@Import(SecurityConfig.class)
class EvaluationControllerTest {

    private static final String PLANNER_PATH = "/evaluation/planner";
    private static final String APP_PATH = "/evaluation/app";
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);
    private static final LoginUser ADMIN =
            new LoginUser(3L, "admin@example.com", null, "テスト 管理者", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EvaluationService evaluationService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        // 既定は「評価できる」（プラン 10、担当プランナー 5）
        when(evaluationService.findEvaluationTarget(1L)).thenReturn(EvaluationTarget.available(10L, 5L));
    }

    // ---- P-21 プランナー評価 ----

    @Test
    void 評価できるときは_担当プランナーの点数とコメント欄を出す() throws Exception {
        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("evaluation/planner-evaluation"))
                .andExpect(model().attribute("maxLength", 500))
                .andExpect(content().string(containsString("name=\"score\"")))
                .andExpect(content().string(containsString("value=\"1\"")))
                .andExpect(content().string(containsString("value=\"5\"")))
                .andExpect(content().string(containsString("name=\"comment\"")))
                .andExpect(content().string(containsString("次へ（アプリの評価）")));
    }

    @Test
    void 評価できないときは_フォームを出さず_理由を出す() throws Exception {
        when(evaluationService.findEvaluationTarget(1L))
                .thenReturn(EvaluationTarget.unavailable("プランが合意されると評価できます"));

        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("まだ評価できません")))
                .andExpect(content().string(containsString("プランが合意されると評価できます")))
                .andExpect(content().string(not(containsString("name=\"score\""))))
                .andExpect(content().string(not(containsString("name=\"comment\""))));
    }

    @Test
    void 保存できたら_アプリの評価へ進み_点数とコメントを渡す() throws Exception {
        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf())
                        .param("score", "4").param("comment", "丁寧に対応してもらえました"))
                .andExpect(redirectedUrl(APP_PATH));
        verify(evaluationService).savePlannerEvaluation(1L, 4, "丁寧に対応してもらえました");
    }

    @Test
    void コメントが空でも_点数だけで保存できて_アプリの評価へ進む() throws Exception {
        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "3"))
                .andExpect(redirectedUrl(APP_PATH));
        verify(evaluationService).savePlannerEvaluation(1L, 3, null);
    }

    @Test
    void 点数が無いときは_保存せず_理由を出して_入力したコメントを残す() throws Exception {
        doThrow(new EvaluationInputException("満足度の点数を選んでください"))
                .when(evaluationService).savePlannerEvaluation(eq(1L), isNull(), any());

        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf())
                        .param("comment", "また相談したいです"))
                .andExpect(redirectedUrl(PLANNER_PATH))
                .andExpect(flash().attribute("errorMessage", "満足度の点数を選んでください"))
                .andExpect(flash().attribute("draft", "また相談したいです"));
    }

    @Test
    void 点数が範囲外やコメントが長すぎるときも_理由を出して同じ画面へ戻す() throws Exception {
        doThrow(new EvaluationInputException("コメントは500字までにしてください"))
                .when(evaluationService).savePlannerEvaluation(eq(1L), eq(4), any());

        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf())
                        .param("score", "4").param("comment", "長い文"))
                .andExpect(redirectedUrl(PLANNER_PATH))
                .andExpect(flash().attribute("errorMessage", "コメントは500字までにしてください"));
    }

    @Test
    void 同時に保存されて_保存されなかったときは_落ちずに理由を出して戻す() throws Exception {
        doThrow(new EvaluationConflictException())
                .when(evaluationService).savePlannerEvaluation(eq(1L), eq(2), any());

        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "2"))
                .andExpect(redirectedUrl(PLANNER_PATH))
                .andExpect(flash().attributeExists("errorMessage"));
    }

    @Test
    void 評価できないプランでの保存は_理由を出して戻す() throws Exception {
        doThrow(new EvaluationNotAvailableException("担当プランナーが決まると評価できます"))
                .when(evaluationService).savePlannerEvaluation(eq(1L), eq(5), any());

        mockMvc.perform(post(PLANNER_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "5"))
                .andExpect(redirectedUrl(PLANNER_PATH))
                .andExpect(flash().attribute("errorMessage", "担当プランナーが決まると評価できます"));
    }

    // ---- P-22 アプリ評価 ----

    @Test
    void アプリ評価の画面は_点数の選択肢を出す() throws Exception {
        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("evaluation/app-evaluation"))
                .andExpect(content().string(containsString("name=\"score\"")))
                .andExpect(content().string(containsString("評価を送る")));
    }

    @Test
    void アプリ評価で評価できないときは_フォームを出さず_理由を出す() throws Exception {
        when(evaluationService.findEvaluationTarget(1L))
                .thenReturn(EvaluationTarget.unavailable("まだプランがありません"));

        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("まだ評価できません")))
                .andExpect(content().string(containsString("まだプランがありません")))
                .andExpect(content().string(not(containsString("name=\"score\""))));
    }

    @Test
    void アプリ評価を保存できたら_感謝の文とマイプランへ戻るリンクを出す() throws Exception {
        mockMvc.perform(post(APP_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "5"))
                .andExpect(redirectedUrl(APP_PATH))
                .andExpect(flash().attribute("saved", true));
        verify(evaluationService).saveAppEvaluation(1L, 5);

        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER)).flashAttr("saved", true))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("評価ありがとうございました")))
                .andExpect(content().string(containsString("href=\"/plan/myplan\"")))
                .andExpect(content().string(not(containsString("name=\"score\""))));
    }

    @Test
    void アプリ評価で点数が無いときは_保存せず_理由を出して戻す() throws Exception {
        doThrow(new EvaluationInputException("満足度の点数を選んでください"))
                .when(evaluationService).saveAppEvaluation(eq(1L), isNull());

        mockMvc.perform(post(APP_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl(APP_PATH))
                .andExpect(flash().attribute("errorMessage", "満足度の点数を選んでください"))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    void アプリ評価の保存で同時の衝突があっても_落ちずに理由を出して戻す() throws Exception {
        doThrow(new EvaluationConflictException())
                .when(evaluationService).saveAppEvaluation(eq(1L), eq(3));

        mockMvc.perform(post(APP_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "3"))
                .andExpect(redirectedUrl(APP_PATH))
                .andExpect(flash().attributeExists("errorMessage"));
    }

    @Test
    void 前回のプランナー評価がある画面は_前回の点数を選び_前回のコメントを入れて出す() throws Exception {
        when(evaluationService.findLatestPlannerEvaluation(10L))
                .thenReturn(Optional.of(new LatestPlannerEvaluation(4, "前回のコメント")));

        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("selectedScore", 4))
                .andExpect(model().attribute("draft", "前回のコメント"))
                .andExpect(content().string(containsString("前回のコメント")))
                .andExpect(content().string(containsString("checked=\"checked\"")));
    }

    @Test
    void 前回のプランナー評価が無い画面は_何も選ばず_コメントも空で出す() throws Exception {
        when(evaluationService.findLatestPlannerEvaluation(10L)).thenReturn(Optional.empty());

        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("selectedScore"))
                .andExpect(content().string(not(containsString("checked=\"checked\""))));
    }

    @Test
    void 入力の誤りで戻ったときは_前回のコメントではなく_入力したコメントと送った点数を出す() throws Exception {
        when(evaluationService.findLatestPlannerEvaluation(10L))
                .thenReturn(Optional.of(new LatestPlannerEvaluation(4, "前回のコメント")));

        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER))
                        .flashAttr("errorMessage", "コメントは500字までにしてください")
                        .flashAttr("draft", "今回のコメント")
                        .flashAttr("selectedScore", 2)
                        .flashAttr("draftReturned", true))
                .andExpect(status().isOk())
                .andExpect(model().attribute("draft", "今回のコメント"))
                .andExpect(model().attribute("selectedScore", 2))
                .andExpect(content().string(containsString("今回のコメント")))
                .andExpect(content().string(not(containsString("前回のコメント"))));
    }

    @Test
    void 入力の誤りで点数が無く戻ったときは_前回の点数を選ばず_入力したコメントを出す() throws Exception {
        when(evaluationService.findLatestPlannerEvaluation(10L))
                .thenReturn(Optional.of(new LatestPlannerEvaluation(4, "前回のコメント")));

        mockMvc.perform(get(PLANNER_PATH).with(user(CUSTOMER))
                        .flashAttr("errorMessage", "満足度の点数を選んでください")
                        .flashAttr("draft", "また相談したいです")
                        .flashAttr("draftReturned", true))
                .andExpect(status().isOk())
                .andExpect(model().attribute("draft", "また相談したいです"))
                .andExpect(content().string(containsString("また相談したいです")))
                .andExpect(content().string(not(containsString("checked=\"checked\""))));
    }

    // ---- P-22 アプリ評価の前回の点数 ----

    @Test
    void 前回のアプリ評価がある画面は_前回の点数を選んだ状態で出す() throws Exception {
        when(evaluationService.findLatestAppScore(10L)).thenReturn(Optional.of(3));

        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("selectedScore", 3))
                .andExpect(content().string(containsString("checked=\"checked\"")));
    }

    @Test
    void アプリ評価が同時の衝突で戻ったときは_送った点数を選んだ状態で出す() throws Exception {
        when(evaluationService.findLatestAppScore(10L)).thenReturn(Optional.of(1));
        doThrow(new EvaluationConflictException())
                .when(evaluationService).saveAppEvaluation(eq(1L), eq(4));

        mockMvc.perform(post(APP_PATH).with(user(CUSTOMER)).with(csrf()).param("score", "4"))
                .andExpect(redirectedUrl(APP_PATH))
                .andExpect(flash().attribute("selectedScore", 4));

        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER))
                        .flashAttr("errorMessage", "保存されませんでした")
                        .flashAttr("selectedScore", 4))
                .andExpect(model().attribute("selectedScore", 4));
    }

    @Test
    void アプリ評価の保存後の画面から_評価を直すリンクでプランナー評価へ戻れる() throws Exception {
        mockMvc.perform(get(APP_PATH).with(user(CUSTOMER)).flashAttr("saved", true))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("評価を直す")))
                .andExpect(content().string(containsString("href=\"/evaluation/planner\"")));
    }

    // ---- 守り（顧客だけ） ----

    @Test
    void ログインしていないと_評価の画面はログイン画面へ送られ_保存もされない() throws Exception {
        mockMvc.perform(get(PLANNER_PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mockMvc.perform(post(APP_PATH).with(csrf()).param("score", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(evaluationService, never()).saveAppEvaluation(anyLong(), any());
    }

    @Test
    void プランナーと管理者は_評価の画面も保存もできない() throws Exception {
        mockMvc.perform(get(PLANNER_PATH).with(user(PLANNER))).andExpect(status().isForbidden());
        mockMvc.perform(get(APP_PATH).with(user(ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(post(PLANNER_PATH).with(user(PLANNER)).with(csrf()).param("score", "5"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(APP_PATH).with(user(ADMIN)).with(csrf()).param("score", "5"))
                .andExpect(status().isForbidden());
        verify(evaluationService, never()).savePlannerEvaluation(anyLong(), any(), any());
        verify(evaluationService, never()).saveAppEvaluation(anyLong(), any());
    }
}
