package com.creepycode.admin.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.creepycode.admin.dto.AdminMemberDetail;
import com.creepycode.admin.dto.AdminMemberEditForm;
import com.creepycode.admin.dto.AdminMemberListItem;
import com.creepycode.admin.repository.MemberRepository;
import com.creepycode.auth.entity.User;
import com.creepycode.auth.entity.UserRole;
import com.creepycode.plan.entity.Plan;
import com.creepycode.plan.repository.PlanRepository;

/**
 * 会員情報管理（P-19）の会員一覧・検索と詳細を作る。
 * 対象は顧客（CUSTOMER）で論理削除されていない会員だけ（プランナー・管理者・削除済みは出さない。メンバーの決定）。
 */
@Service
public class AdminMemberService {

    private static final String NO_DATE = "-";
    private static final String UNASSIGNED_PLANNER = "未定";
    private static final String UNKNOWN_PLANNER = "（不明）";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private final MemberRepository memberRepository;
    private final PlanRepository planRepository;

    public AdminMemberService(MemberRepository memberRepository, PlanRepository planRepository) {
        this.memberRepository = memberRepository;
        this.planRepository = planRepository;
    }

    /**
     * 会員の一覧を返す。keyword が空（または空白だけ）なら全員。
     * 入れた文字が氏名かメールアドレスに含まれる会員を出す（大文字・小文字は区別しない。メンバーの決定）。
     */
    @Transactional(readOnly = true)
    public List<AdminMemberListItem> searchMembers(String keyword) {
        String word = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return memberRepository.findByRoleAndDeletedAtIsNullOrderByCreatedAtDesc(UserRole.CUSTOMER).stream()
                .filter(user -> word.isEmpty()
                        || containsIgnoreCase(user.getName(), word)
                        || containsIgnoreCase(user.getEmail(), word))
                .map(this::toListItem)
                .toList();
    }

    /**
     * 会員の詳細を返す。対象は顧客で論理削除されていない会員だけ。
     * 存在しない・顧客でない・削除済みの id は空を返す（呼ぶ側で一覧に戻す）。
     * 最新プランがあれば、その状態の表示名と担当プランナーの名前を入れる。
     */
    @Transactional(readOnly = true)
    public Optional<AdminMemberDetail> findDetail(Long userId) {
        return memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, UserRole.CUSTOMER)
                .map(this::toDetail);
    }

    /** 変更の結果。SAVED は保存できた、NOT_FOUND は対象の会員がいない（顧客でない・削除済みを含む）、EMAIL_TAKEN は同じメールアドレスをほかの利用者が使っている。 */
    public enum UpdateResult {
        SAVED, NOT_FOUND, EMAIL_TAKEN
    }

    /**
     * 変更画面に最初に入れる、今の氏名とメールアドレスを返す。対象は顧客で論理削除されていない会員だけ。
     * 存在しない・顧客でない・削除済みの id は空を返す（呼ぶ側で一覧に戻す）。
     */
    @Transactional(readOnly = true)
    public Optional<AdminMemberEditForm> findEditForm(Long userId) {
        return memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, UserRole.CUSTOMER)
                .map(user -> {
                    AdminMemberEditForm form = new AdminMemberEditForm();
                    form.setName(user.getName());
                    form.setEmail(user.getEmail());
                    return form;
                });
    }

    /**
     * 氏名とメールアドレスを書き換え、更新日（UPDATED_AT）を今の日時にする（メンバーの決定）。
     * 種別（ROLE）とパスワードは変えない。メールアドレスは小文字にそろえて保存する（会員登録と同じ）。
     * 同じメールアドレスをほかの利用者（削除済みを含む）が使っていれば保存せず EMAIL_TAKEN を返す。
     */
    @Transactional
    public UpdateResult updateMember(Long userId, AdminMemberEditForm form) {
        Optional<User> target = memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, UserRole.CUSTOMER);
        if (target.isEmpty()) {
            return UpdateResult.NOT_FOUND;
        }
        String email = form.getEmail().strip().toLowerCase(Locale.ROOT);
        if (memberRepository.existsByEmailIgnoreCaseAndUserIdNot(email, userId)) {
            return UpdateResult.EMAIL_TAKEN;
        }
        User user = target.get();
        user.setName(form.getName().strip());
        user.setEmail(email);
        user.setUpdatedAt(LocalDateTime.now());
        memberRepository.save(user);
        return UpdateResult.SAVED;
    }

    /**
     * 会員を論理削除する。DELETED_AT に今の日時を入れる（行は消さない。メンバーの決定）。
     * 更新日（UPDATED_AT）も今の日時にする（F-3 の変更と同じく、行を書き換えたときは更新日も入れる）。
     * 対象は顧客で論理削除されていない会員だけ。顧客でない（管理者自身・プランナーを含む）・削除済み・存在しない id は削除せず false を返す。
     */
    @Transactional
    public boolean deleteMember(Long userId) {
        Optional<User> target = memberRepository.findByUserIdAndRoleAndDeletedAtIsNull(userId, UserRole.CUSTOMER);
        if (target.isEmpty()) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        User user = target.get();
        user.setDeletedAt(now);
        user.setUpdatedAt(now);
        memberRepository.save(user);
        return true;
    }

    /** 文字（氏名・メール）に word（小文字にしてある）が含まれるかを返す。文字が無いときは含まないとする。 */
    private boolean containsIgnoreCase(String text, String word) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(word);
    }

    private AdminMemberListItem toListItem(User user) {
        return new AdminMemberListItem(user.getUserId(), user.getName(), user.getEmail(), formatDate(user.getCreatedAt()));
    }

    private AdminMemberDetail toDetail(User user) {
        Optional<Plan> latestPlan = planRepository.findFirstByUserIdOrderByCreatedAtDesc(user.getUserId());
        boolean hasPlan = latestPlan.isPresent();
        String statusLabel = "";
        String plannerName = "";
        if (hasPlan) {
            Plan plan = latestPlan.get();
            statusLabel = plan.getStatus() == null ? "" : plan.getStatus().getLabel();
            plannerName = findPlannerName(plan.getPlannerId());
        }
        return new AdminMemberDetail(
                user.getUserId(),
                user.getName(),
                user.getEmail(),
                formatDate(user.getCreatedAt()),
                formatDate(user.getUpdatedAt()),
                hasPlan,
                statusLabel,
                plannerName);
    }

    /** 担当プランナーの名前を返す。担当が未定なら「未定」、担当の利用者が見つからないときは「（不明）」。 */
    private String findPlannerName(Long plannerId) {
        if (plannerId == null) {
            return UNASSIGNED_PLANNER;
        }
        return memberRepository.findById(plannerId)
                .map(User::getName)
                .orElse(UNKNOWN_PLANNER);
    }

    /** 日時を「2026/11/05」の表示文字にする。日時が無いときは「-」。 */
    private String formatDate(LocalDateTime dateTime) {
        return dateTime == null ? NO_DATE : dateTime.format(DATE_FORMAT);
    }
}
