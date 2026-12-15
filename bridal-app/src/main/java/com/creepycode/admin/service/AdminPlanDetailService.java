package com.creepycode.admin.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminPlanDetail;
import com.creepycode.admin.dto.AdminPlanDetail.EstimateRow;
import com.creepycode.admin.dto.AdminPlanDetail.NamedRef;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.repository.UserRepository;
import com.creepycode.hearing.service.AiChatService;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.entity.PlanOption;
import com.creepycode.plan.entity.PriceMaster;
import com.creepycode.plan.repository.PlanOptionRepository;
import com.creepycode.plan.repository.PlanRepository;
import com.creepycode.plan.repository.PriceMasterRepository;
import com.creepycode.plan.service.MyPlanService;

/**
 * 管理者用のプラン詳細（F-1）の中身を作る。プランを1件、どの担当・どの状態でも読める。
 * 大枠と価値観の要点は MyPlanService.buildView（顧客・プランナーと同じ読み方）、かんたん質問の答えは AiChatService.findAnswerItems を使う。
 * 会話の履歴とメールアドレスは読まない・出さない。
 */
@Service
public class AdminPlanDetailService {

    static final String UNKNOWN_NAME = "（不明）";
    static final String UNDECIDED_NAME = "未定";
    static final String DELETED_SUFFIX = "（削除済み）";
    static final String DELETED_ITEM_NAME = "（削除済みのアイテム）";

    private final PlanRepository planRepository;
    private final UserRepository userRepository;
    private final MyPlanService myPlanService;
    private final AiChatService aiChatService;
    private final PlanOptionRepository planOptionRepository;
    private final PriceMasterRepository priceMasterRepository;

    public AdminPlanDetailService(PlanRepository planRepository, UserRepository userRepository,
            MyPlanService myPlanService, AiChatService aiChatService, PlanOptionRepository planOptionRepository,
            PriceMasterRepository priceMasterRepository) {
        this.planRepository = planRepository;
        this.userRepository = userRepository;
        this.myPlanService = myPlanService;
        this.aiChatService = aiChatService;
        this.planOptionRepository = planOptionRepository;
        this.priceMasterRepository = priceMasterRepository;
    }

    /** プランの詳細を返す。プランが無ければ空（画面では一覧へ戻して知らせる）。 */
    @Transactional(readOnly = true)
    public Optional<AdminPlanDetail> findDetail(Long planId) {
        if (planId == null) {
            return Optional.empty();
        }
        return planRepository.findById(planId).map(this::toDetail);
    }

    private AdminPlanDetail toDetail(Plan plan) {
        List<EstimateRow> options = estimateRows(plan.getPlanId());
        long total = options.stream().mapToLong(EstimateRow::subtotal).sum();
        return new AdminPlanDetail(
                plan.getPlanId(),
                plan.getStatus().getLabel(),
                customerRef(plan.getUserId()),
                plannerRef(plan.getPlannerId()),
                plan.getCreatedAt(),
                plan.getUpdatedAt(),
                plan.getAssignedAt(),
                myPlanService.buildView(plan),
                plan.getPlannerPlan(),
                aiChatService.findAnswerItems(plan.getUserId()),
                options,
                total);
    }

    /** お客様の名前。見つからなければ「（不明）」、削除済みなら「（削除済み）」を付けてリンクにはしない。 */
    private NamedRef customerRef(Long userId) {
        if (userId == null) {
            return new NamedRef(null, UNKNOWN_NAME, false);
        }
        return userRef(userId);
    }

    /** 担当プランナーの名前。未定（NULL）なら「未定」、見つからなければ「（不明）」。 */
    private NamedRef plannerRef(Long plannerId) {
        if (plannerId == null) {
            return new NamedRef(null, UNDECIDED_NAME, false);
        }
        return userRef(plannerId);
    }

    private NamedRef userRef(Long userId) {
        return userRepository.findById(userId)
                .map(this::namedRef)
                .orElseGet(() -> new NamedRef(userId, UNKNOWN_NAME, false));
    }

    private NamedRef namedRef(User user) {
        if (user.getDeletedAt() != null) {
            return new NamedRef(user.getUserId(), user.getName() + DELETED_SUFFIX, false);
        }
        return new NamedRef(user.getUserId(), user.getName(), true);
    }

    /**
     * 見積の行（PLAN_OPTIONS）を、登録の順で作る。料金マスタは1回でまとめて引く。
     * 料金マスタが無い・削除済みのアイテムは「（削除済みのアイテム）」にし、カテゴリは空にする。
     * 単価と数量は、プランに保存した値（PLAN_OPTIONS の UNIT_PRICE・QUANTITY）を使う。
     */
    private List<EstimateRow> estimateRows(Long planId) {
        List<PlanOption> options = planOptionRepository.findAllByPlanIdOrderByOptionIdAsc(planId);
        if (options.isEmpty()) {
            return List.of();
        }
        List<Long> itemIds = options.stream().map(PlanOption::getItemId).distinct().toList();
        Map<Long, PriceMaster> itemsById = priceMasterRepository.findAllById(itemIds).stream()
                .collect(Collectors.toMap(PriceMaster::getItemId, item -> item, (first, second) -> first));
        return options.stream()
                .map(option -> estimateRow(option, itemsById.get(option.getItemId())))
                .toList();
    }

    private EstimateRow estimateRow(PlanOption option, PriceMaster item) {
        boolean missing = item == null || item.isDeleted();
        return new EstimateRow(
                missing ? DELETED_ITEM_NAME : item.getItemName(),
                missing ? "" : item.getCategory(),
                option.getQuantity() == null ? 0 : option.getQuantity(),
                option.getUnitPrice() == null ? 0 : option.getUnitPrice(),
                option.getSubtotal());
    }
}
