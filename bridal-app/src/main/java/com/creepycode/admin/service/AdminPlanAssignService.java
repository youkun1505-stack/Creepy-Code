package com.creepycode.admin.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AssigningPlanRow;
import com.creepycode.admin.dto.PlanAssignDetail;
import com.creepycode.admin.dto.PlannerOption;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.dto.HearingAnswerItemView;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanAssignment;
import com.creepycode.plan.entity.PlanStatus;
import com.creepycode.plan.repository.PlanAssignmentRepository;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.service.PlanDraft;
import com.creepycode.plan.service.PlanDraftFormatException;
import com.creepycode.plan.service.PlanDraftJson;
import com.creepycode.plan.service.ValueSummary;

/**
 * 管理者の担当割り当て（P-23・F-3）。「プランナーアサイン中」のプランに担当プランナーを割り当てる。
 * 割り当てると、担当プランナーと割り当て日時を入れて、状態を「プランナー準備中」にする。
 */
@Service
public class AdminPlanAssignService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminPlanAssignService.class);

    /** 割り当ての結果。割り当てられたのは ASSIGNED だけで、ほかはプランを変えずに理由だけ返す。 */
    public enum AssignStatus {
        /** 割り当てた。 */
        ASSIGNED,
        /** そのプランが無い。 */
        PLAN_NOT_FOUND,
        /** プランの状態が「プランナーアサイン中」ではない。 */
        NOT_ASSIGNING,
        /** 選んだ人が、削除されていないプランナーではない（ROLE が PLANNER でない・いない）。 */
        PLANNER_NOT_FOUND
    }

    private final PlanRepository planRepository;
    private final PlanAssignmentRepository planAssignmentRepository;
    private final UserRepository userRepository;
    private final PlanDraftJson draftJson;
    private final AiChatService aiChatService;
    private final Clock clock;

    @Autowired
    public AdminPlanAssignService(PlanRepository planRepository, PlanAssignmentRepository planAssignmentRepository,
            UserRepository userRepository, PlanDraftJson draftJson, AiChatService aiChatService) {
        this(planRepository, planAssignmentRepository, userRepository, draftJson, aiChatService,
                Clock.systemDefaultZone());
    }

    /** テスト用：今の日時を決められるように、Clock を受け取る。 */
    AdminPlanAssignService(PlanRepository planRepository, PlanAssignmentRepository planAssignmentRepository,
            UserRepository userRepository, PlanDraftJson draftJson, AiChatService aiChatService, Clock clock) {
        this.planRepository = planRepository;
        this.planAssignmentRepository = planAssignmentRepository;
        this.userRepository = userRepository;
        this.draftJson = draftJson;
        this.aiChatService = aiChatService;
        this.clock = clock;
    }

    /**
     * 「プランナーアサイン中」のプランを、更新日時の古い順に一覧にする。
     * お客様の名前は、一覧のぶんをまとめて1回で引く（1件ずつ引かない）。
     */
    @Transactional(readOnly = true)
    public List<AssigningPlanRow> findAssigningPlans() {
        List<Plan> plans = planRepository.findByStatusOrderByUpdatedAtAsc(PlanStatus.PLANNER_ASSIGNING);
        Map<Long, String> customerNames = customerNames(plans.stream().map(Plan::getUserId).toList());
        return plans.stream()
                .map(plan -> new AssigningPlanRow(plan.getPlanId(), plan.getUpdatedAt(),
                        customerName(customerNames, plan.getUserId())))
                .toList();
    }

    /** 1件のプランの詳細（大枠・価値観の要点・プランナーの一覧と担当件数）を作る。プランが無ければ空。 */
    @Transactional(readOnly = true)
    public Optional<PlanAssignDetail> findDetail(Long planId) {
        return planRepository.findById(planId).map(this::toDetail);
    }

    /**
     * 選んだプランナーを、そのプランの担当にする。
     * プランを取り直して、状態が「プランナーアサイン中」で、プランナーが削除されていない PLANNER のときだけ更新する。
     * 更新は、DB 側で「状態が今もプランナーアサイン中」の行だけに条件をつける（同時に割り当てた人がいても上書きしない）。
     * 条件付き更新の件数が 0 なら、そのあいだに状態が変わっていたので NOT_ASSIGNING を返す。
     * 担当プランナー（PLANNER_ID）と割り当て日時（ASSIGNED_AT）と更新日時（UPDATED_AT）は、同じ今の日時にそろえる。
     */
    @Transactional
    public AssignStatus assign(Long planId, Long plannerId) {
        Optional<Plan> found = planRepository.findById(planId);
        if (found.isEmpty()) {
            return AssignStatus.PLAN_NOT_FOUND;
        }
        if (found.get().getStatus() != PlanStatus.PLANNER_ASSIGNING) {
            return AssignStatus.NOT_ASSIGNING;
        }
        if (plannerId == null || userRepository.findByUserIdAndRoleAndDeletedAtIsNull(plannerId, UserRole.PLANNER).isEmpty()) {
            return AssignStatus.PLANNER_NOT_FOUND;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = planRepository.assignPlannerIfAssigning(planId, plannerId,
                PlanStatus.PLANNER_ASSIGNING, PlanStatus.PLANNER_PREPARING, now);
        if (updated == 0) {
            return AssignStatus.NOT_ASSIGNING;
        }
        // 前の担当履歴があれば閉じ、新しい担当履歴を1件追加する
        planAssignmentRepository.closeActiveAssignments(planId, now);
        planAssignmentRepository.save(new PlanAssignment(planId, plannerId, now));
        return AssignStatus.ASSIGNED;
    }

    private PlanAssignDetail toDetail(Plan plan) {
        boolean assigning = plan.getStatus() == PlanStatus.PLANNER_ASSIGNING;
        List<PlanAssignDetail.DraftItem> draftItems = List.of();
        ValueSummary values = null;
        boolean readable = plan.getAiDraft() != null && plan.getValueSummary() != null;
        if (readable) {
            try {
                PlanDraft draft = draftJson.readDraft(plan.getAiDraft());
                draftItems = draft.items().stream()
                        .map(item -> new PlanAssignDetail.DraftItem(item.item().getLabel(), item.proposal(), item.reason()))
                        .toList();
                values = draftJson.readValues(plan.getValueSummary());
            } catch (PlanDraftFormatException e) {
                LOGGER.error("保存されたプランを読めませんでした（planId={}）：{}", plan.getPlanId(), e.getMessage());
                readable = false;
                draftItems = List.of();
                values = null;
            }
        } else {
            LOGGER.error("プランの大枠か価値観の要点がありません（planId={}）", plan.getPlanId());
        }
        List<Long> customerIds = plan.getUserId() == null ? List.of() : List.of(plan.getUserId());
        String customerName = customerName(customerNames(customerIds), plan.getUserId());
        List<HearingAnswerItemView> answerItems = plan.getUserId() == null
                ? List.of()
                : aiChatService.findAnswerItems(plan.getUserId());
        return new PlanAssignDetail(plan.getPlanId(), plan.getStatus().getLabel(), assigning, readable,
                draftItems, values, findPlannerOptions(), customerName, answerItems);
    }

    /**
     * お客様の名前を、会員番号の表にまとめて1回で引く（見つからない会員番号は表に入らない）。
     * 削除済みの会員は「（削除済み）」を付けた名前にする。会員番号が無いときは空の表を返す。
     */
    private Map<Long, String> customerNames(List<Long> userIds) {
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(ids)) {
            String name = user.getDeletedAt() == null
                    ? user.getName()
                    : user.getName() + AdminPlanDetailService.DELETED_SUFFIX;
            names.putIfAbsent(user.getUserId(), name);
        }
        return names;
    }

    /** 表から、お客様の名前を取り出す。会員番号が無いか表に無ければ「（不明）」。 */
    private static String customerName(Map<Long, String> names, Long userId) {
        if (userId == null) {
            return AdminPlanDetailService.UNKNOWN_NAME;
        }
        return names.getOrDefault(userId, AdminPlanDetailService.UNKNOWN_NAME);
    }

    /** 削除されていないプランナーを、会員番号の順に、担当件数つきで並べる。プランナーが0人なら空。 */
    private List<PlannerOption> findPlannerOptions() {
        List<User> planners = userRepository.findByRoleAndDeletedAtIsNullOrderByUserIdAsc(UserRole.PLANNER);
        if (planners.isEmpty()) {
            return List.of();
        }
        List<Long> plannerIds = planners.stream().map(User::getUserId).toList();
        Map<Long, Long> countByPlanner = planRepository.findByPlannerIdIn(plannerIds).stream()
                .collect(Collectors.groupingBy(Plan::getPlannerId, Collectors.counting()));
        return planners.stream()
                .map(planner -> new PlannerOption(planner.getUserId(), planner.getName(),
                        countByPlanner.getOrDefault(planner.getUserId(), 0L).intValue()))
                .toList();
    }
}
