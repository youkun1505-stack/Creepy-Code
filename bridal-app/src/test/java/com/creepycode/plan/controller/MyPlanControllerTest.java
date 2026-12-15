package com.creepycode.plan.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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

import java.time.LocalDateTime;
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

import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.service.LoginUser;
import com.creepycode.common.config.SecurityConfig;
import com.creepycode.plan.dto.MyPlanView;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.service.MyPlanService;
import com.creepycode.plan.service.MyPlanService.SendResult;

/**
 * マイプラン（P-12）の Controller のテスト。DB は使わず、Service は偽物にする。
 */
@WebMvcTest(MyPlanController.class)
@Import(SecurityConfig.class)
class MyPlanControllerTest {

    private static final String PATH = "/plan/myplan";
    private static final LoginUser CUSTOMER =
            new LoginUser(1L, "customer@example.com", null, "テスト 顧客", UserRole.CUSTOMER);
    private static final LoginUser PLANNER =
            new LoginUser(2L, "planner@example.com", null, "テスト プランナー", UserRole.PLANNER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MyPlanService myPlanService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private final Plan plan = new Plan();

    @BeforeEach
    void setUp() {
        plan.setStatus(PlanStatus.CUSTOMER_DRAFT_REVIEW);
        plan.setAiDraft("{\"items\":[]}");
        when(myPlanService.findPlan(1L)).thenReturn(Optional.of(plan));
        when(myPlanService.buildView(plan)).thenReturn(planView(false, true));
    }

    @Test
    void ログインしていないとログイン画面へ送る() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void 顧客でなければトップへ戻す() throws Exception {
        mockMvc.perform(get(PATH).with(user(PLANNER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
        verify(myPlanService, never()).findPlan(any());
    }

    @Test
    void プランが無ければトップへ戻す() throws Exception {
        when(myPlanService.findPlan(1L)).thenReturn(Optional.empty());

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void 作成中で大枠がまだできていなければ生成中の画面へ進める() throws Exception {
        plan.setStatus(PlanStatus.CREATING);
        plan.setAiDraft(null);

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan/generating"));
        verify(myPlanService, never()).buildView(any());
    }

    @Test
    void 作成中でないのに大枠が欠けていても_生成中へは送らず画面を出す() throws Exception {
        // 生成中へ送ると「もうできている」「送付後」が返ってここへ戻り、行ったり来たりになるため
        when(myPlanService.buildView(plan)).thenReturn(planView(false, false));
        for (PlanStatus status : List.of(PlanStatus.CUSTOMER_DRAFT_REVIEW, PlanStatus.PLANNER_ASSIGNING)) {
            plan.setStatus(status);
            plan.setAiDraft(null);

            mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                    .andExpect(status().isOk())
                    .andExpect(view().name("plan/myplan"))
                    .andExpect(content().string(containsString("プランを表示できませんでした")));
        }
    }

    @Test
    void AIが作った文はエスケープして出す() throws Exception {
        when(myPlanService.buildView(plan)).thenReturn(new MyPlanView("AI提案確認中", true,
                List.of(new MyPlanView.Item("concept", "コンセプト", "<script>alert(1)</script>", "<b>理由</b>")),
                List.of(new MyPlanView.Point("<img src=x>", "")), List.of(), List.of(), false,
                LocalDateTime.of(2026, 10, 30, 10, 0)));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<b>理由</b>"))))
                .andExpect(content().string(not(containsString("<img src=x>"))));
    }

    @Test
    void トップに戻るリンクを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(content().string(containsString("<a href=\"/\">トップに戻る</a>")));
    }

    @Test
    void 大枠の項目と価値観の要点とステータスを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(view().name("plan/myplan"))
                .andExpect(content().string(containsString("マイプラン")))
                .andExpect(content().string(containsString("AI提案確認中")))
                .andExpect(content().string(containsString("data-plan-item=\"concept\"")))
                .andExpect(content().string(containsString("コンセプト")))
                .andExpect(content().string(containsString("森の中のガーデンで、ゆったりと")))
                .andExpect(content().string(containsString("「ナチュラル」が好きと答えたため")))
                .andExpect(content().string(containsString("大事にしていること")))
                .andExpect(content().string(containsString("家族との時間")))
                .andExpect(content().string(containsString("削ってよい順")))
                .andExpect(content().string(containsString("引出物")))
                .andExpect(content().string(containsString("/css/plan.css")))
                .andExpect(content().string(not(containsString("回答が変わっています"))))
                .andExpect(content().string(not(containsString("プランを表示できませんでした"))));
    }

    @Test
    void 回答が変わっていれば作り直しを勧める() throws Exception {
        when(myPlanService.buildView(plan)).thenReturn(planView(true, true));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("回答が変わっています")))
                .andExpect(content().string(containsString("href=\"/plan/generating\"")));
    }

    @Test
    void 保存されたプランを読めなければその旨を出す() throws Exception {
        when(myPlanService.buildView(plan)).thenReturn(planView(false, false));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランを表示できませんでした")))
                .andExpect(content().string(not(containsString("data-plan-item"))));
    }

    // ---- ［プランナーに相談する］（送付） ----

    private static final String SEND_PATH = "/plan/myplan/send";

    @Test
    void AI提案確認中でプランを読めれば_プランナーに相談するボタンを出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/plan/myplan/send\"")))
                .andExpect(content().string(containsString("プランナーに相談する</button>")))
                .andExpect(content().string(containsString("送ったあとは、かんたん質問を変えられません。")))
                .andExpect(content().string(not(containsString("準備中です"))))
                .andExpect(content().string(not(containsString("プランを作り直しています。"))))
                .andExpect(content().string(not(containsString("担当が決まるまで、もうしばらくお待ちください。"))));
    }

    @Test
    void 作り直しの最中は_ボタンを出さず_その旨を出す() throws Exception {
        when(myPlanService.isRegenerating(1L)).thenReturn(true);

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/plan/myplan/send"))))
                .andExpect(content().string(containsString("プランを作り直しています。終わると、プランナーに相談できます。")));
    }

    @Test
    void 作り直しの最中に送ろうとしたら_エラーを出してマイプランへ戻す() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.REGENERATING);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/plan/myplan"))
                .andExpect(flash().attribute("flashError", "プランを作り直しています。終わってから送ってください。"));
    }

    @Test
    void プランを読めなければ_プランナーに相談するボタンを出さない() throws Exception {
        when(myPlanService.buildView(plan)).thenReturn(planView(false, false));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/plan/myplan/send"))));
    }

    @Test
    void 送ったあとは_ボタンを出さず_担当を決めていることを出す() throws Exception {
        plan.setStatus(PlanStatus.PLANNER_ASSIGNING);

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/plan/myplan/send"))))
                .andExpect(content().string(containsString("担当が決まるまで、もうしばらくお待ちください。")));
    }

    @Test
    void 担当が決まったあとは_ボタンも担当を決めている案内も出さない() throws Exception {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/plan/myplan/send"))))
                .andExpect(content().string(not(containsString("担当が決まるまで、もうしばらくお待ちください。"))));
    }

    @Test
    void 送るとマイプランへ戻し_送ったことを1回だけ出す() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.SENT);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/plan/myplan"))
                .andExpect(flash().attribute("flashMessage", "プランナーに送りました。担当が決まるまでお待ちください。"));
        verify(myPlanService).sendToPlanner(1L);
    }

    @Test
    void 送った直後の画面では_送ったことの文を出し_担当を決めている案内は重ねない() throws Exception {
        plan.setStatus(PlanStatus.PLANNER_ASSIGNING);

        mockMvc.perform(get(PATH).with(user(CUSTOMER))
                        .flashAttr("flashMessage", "プランナーに送りました。担当が決まるまでお待ちください。"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("プランナーに送りました。担当が決まるまでお待ちください。")))
                .andExpect(content().string(not(containsString("担当が決まるまで、もうしばらくお待ちください。"))));
    }

    @Test
    void もう送ってあれば_その旨を出してマイプランへ戻す() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.ALREADY_SENT);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/plan/myplan"))
                .andExpect(flash().attribute("flashMessage", "このプランは、もうプランナーに送っています。"));
    }

    @Test
    void まだ送れない状態なら_エラーを出してマイプランへ戻す() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.NOT_READY);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/plan/myplan"))
                .andExpect(flash().attribute("flashError", "いまはプランを送れません。画面を読み込み直してください。"));
    }

    @Test
    void プランを読めないときは_エラーを出してマイプランへ戻す() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.UNREADABLE);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/plan/myplan"))
                .andExpect(flash().attribute("flashError", "プランを読めなかったため、送れませんでした。お店にお問い合わせください。"));
    }

    @Test
    void エラーの文は画面に出す() throws Exception {
        mockMvc.perform(get(PATH).with(user(CUSTOMER))
                        .flashAttr("flashError", "いまはプランを送れません。画面を読み込み直してください。"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("role=\"alert\"")))
                .andExpect(content().string(containsString("いまはプランを送れません。画面を読み込み直してください。")));
    }

    @Test
    void プランが無ければトップへ戻す_送るとき() throws Exception {
        when(myPlanService.sendToPlanner(1L)).thenReturn(SendResult.NO_PLAN);

        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)).with(csrf()))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void 顧客でなければ送らずにトップへ戻す() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(PLANNER)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
        verify(myPlanService, never()).sendToPlanner(any());
    }

    @Test
    void ログインしていないと送れず_ログイン画面へ送る() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/auth/login"));
        verify(myPlanService, never()).sendToPlanner(any());
    }

    @Test
    void CSRFの印が無い送信は受け付けない() throws Exception {
        mockMvc.perform(post(SEND_PATH).with(user(CUSTOMER)))
                .andExpect(status().isForbidden());
        verify(myPlanService, never()).sendToPlanner(any());
    }

    private static final String EVALUATE_LINK = "<a href=\"/evaluation/planner\">満足度を評価する</a>";

    @Test
    void 合意済みでも_満足度評価へのリンクを出さない() throws Exception {
        plan.setStatus(PlanStatus.AGREED);

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(EVALUATE_LINK))))
                .andExpect(content().string(not(containsString("満足度を評価する"))))
                .andExpect(content().string(not(containsString("/evaluation/planner"))));
    }

    @Test
    void 合意済みの印だけ付いていても_満足度評価へのリンクを出さない() throws Exception {
        plan.setStatus(PlanStatus.PLANNER_PREPARING);
        plan.setAgreedAt(LocalDateTime.of(2026, 12, 1, 10, 0));

        mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(EVALUATE_LINK))))
                .andExpect(content().string(not(containsString("満足度を評価する"))))
                .andExpect(content().string(not(containsString("/evaluation/planner"))));
    }

    @Test
    void 合意前のプランには_満足度評価へのリンクを出さない() throws Exception {
        for (PlanStatus status : List.of(PlanStatus.CUSTOMER_DRAFT_REVIEW, PlanStatus.PLANNER_ASSIGNING,
                PlanStatus.PLANNER_PREPARING, PlanStatus.CUSTOMER_REVIEWING)) {
            plan.setStatus(status);
            plan.setAgreedAt(null);

            mockMvc.perform(get(PATH).with(user(CUSTOMER)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/evaluation/planner"))));
        }
    }

    private MyPlanView planView(boolean answersChanged, boolean readable) {
        if (!readable) {
            return new MyPlanView("AI提案確認中", false, List.of(), List.of(), List.of(), List.of(), answersChanged,
                    LocalDateTime.of(2026, 10, 30, 10, 0));
        }
        return new MyPlanView("AI提案確認中", true,
                List.of(new MyPlanView.Item("concept", "コンセプト", "森の中のガーデンで、ゆったりと", "「ナチュラル」が好きと答えたため")),
                List.of(new MyPlanView.Point("家族との時間", "少人数でゆっくり話したい")),
                List.of(new MyPlanView.Point("引出物", "こだわりがない")), List.of("引出物"), answersChanged,
                LocalDateTime.of(2026, 10, 30, 10, 0));
    }
}
