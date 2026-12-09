package com.creepycode.plan.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 顧客ごとの「プランを触っている最中」の印。プランの生成・作り直し（P-11）と、プランナーへの送付（P-12）が重ならないようにする。
 * 作り直しの AI 待ち（最大10分）の間に送られると、作り直しの結果が捨てられたり、保存と重なって状態が戻ったりするため。
 * アプリ1つの中だけで効く（アプリを2つ並べて動かす作りにはしていない）。
 */
@Component
public class PlanUserLock {

    // いまプランを触っている顧客（USER_ID）
    private final Map<Long, Boolean> busy = new ConcurrentHashMap<>();

    /** 印を付ける。付けられたら true、ほかの処理がもう付けていたら false。true のときは、終わったら必ず unlock する。 */
    public boolean tryLock(Long userId) {
        return busy.putIfAbsent(userId, Boolean.TRUE) == null;
    }

    /** 印を外す。 */
    public void unlock(Long userId) {
        busy.remove(userId);
    }

    /** いま印が付いているか（作り直しなどの最中か）を返す。 */
    public boolean isLocked(Long userId) {
        return busy.containsKey(userId);
    }
}
