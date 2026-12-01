package com.creepycode.admin.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 会員情報管理（P-19）の変更画面の入力内容（氏名とメールアドレスだけ）。
 * 種別（ROLE）・パスワードは入力させないので、ここには入れない（メンバーの決定）。
 * 入力の決まりは会員登録（RegisterForm）と同じで、T-01 USERS の列の長さ（氏名100文字・メールアドレス255文字）に合わせている。
 */
public class AdminMemberEditForm {

    @NotBlank(message = "氏名を入力してください")
    @Size(max = 100, message = "氏名は100文字以内で入力してください")
    // @NotBlank は全角の空白を空白とみなさないので、全角の空白を含む空白だけの氏名をここで弾く
    // （半角の空白だけ・未入力は @NotBlank に任せ、同じメッセージが2つ並ばないようにしている）
    @Pattern(regexp = "^\\s*$|.*[^\\s\\u3000].*", message = "氏名を入力してください")
    private String name;

    @NotBlank(message = "メールアドレスを入力してください")
    @Email(message = "メールアドレスの形で入力してください（例：hanako@example.com）")
    @Size(max = 255, message = "メールアドレスは255文字以内で入力してください")
    private String email;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
}
