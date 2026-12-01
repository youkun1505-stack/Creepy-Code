package com.creepycode.chat.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.creepycode.chat.entity.ChatFile;

/**
 * チャットの添付ファイル（T-08 FILES）の DB アクセス。
 */
public interface ChatFileRepository extends JpaRepository<ChatFile, Long> {

    /** 指定したメッセージ群に付いている添付を取り出す（一覧の表示用）。 */
    List<ChatFile> findByMessageIdIn(Collection<Long> messageIds);
}
