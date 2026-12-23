package com.vynk.app.networking;

/** Error raised by the VYNK networking layer. */
public class ApiException extends Exception {
    public final int code;
    public final String rawMessage;

    public ApiException(int code, String message) {
        super(message == null ? ("HTTP " + code) : message);
        this.code = code;
        this.rawMessage = message == null ? "" : message;
    }

    public boolean isNetwork() {
        return code == 0;
    }

    public boolean isAuth() {
        return code == 401 || code == 403;
    }

    /** Converts backend error codes into short, user friendly text. */
    public String friendly() {
        String m = rawMessage == null ? "" : rawMessage.trim();
        String lower = m.toLowerCase();
        if (code == 0) {
            if (lower.length() > 0) return m;
            return "No connection. Check your internet and try again.";
        }
        if (m.contains("you_are_busy")) return "You are already in a call.";
        if (m.contains("callee_busy")) return "This person is busy right now.";
        if (m.contains("call_not_ringing")) return "This call is no longer ringing.";
        if (m.contains("call_ended")) return "The call has ended.";
        if (m.contains("call_not_found")) return "This call no longer exists.";
        if (m.equals("blocked") || lower.contains("blocked")) return "This user is not available.";
        if (m.contains("admin_required")) return "Only group admins can do this.";
        if (m.contains("not_a_member")) return "You are no longer a member of this chat.";
        if (m.contains("not_a_group")) return "This is not a group.";
        if (m.contains("cannot_remove_creator")) return "The group creator can't be removed.";
        if (m.contains("only_creator_can_remove_admin")) return "Only the group creator can remove an admin.";
        if (m.contains("cannot_demote_creator")) return "The group creator stays an admin.";
        if (m.contains("cannot_demote_self")) return "You can't remove your own admin role.";
        if (m.contains("use_leave_group")) return "Use Leave group to leave.";
        if (m.contains("member_not_found")) return "That member is no longer in the group.";
        if (m.contains("invalid_group_name")) return "Group name must be 1 to 60 characters.";
        if (m.contains("description_too_long")) return "Description is too long.";
        if (m.contains("invalid_recipient")) return "Invalid recipient.";
        if (m.contains("user_not_found")) return "User not found.";
        if (m.contains("not_found")) return "This profile is not available.";
        if (m.contains("audience_required") || m.contains("invalid_audience")) return "Select at least one contact.";
        if (m.contains("invalid_privacy")) return "Invalid privacy option.";
        if (m.contains("invalid_kind")) return "Unsupported item type.";
        if (m.contains("empty_message")) return "Message can't be empty.";
        if (m.contains("message_deleted")) return "This message was deleted.";
        if (m.contains("caption_too_long")) return "Caption is too long.";
        if (m.contains("invalid_phone_hash")) return "Invalid contact data.";
        if (m.contains("payload_too_large")) return "The data is too large.";
        if (m.contains("invalid login credentials")) return "Wrong email or password.";
        if (m.contains("email not confirmed")) return "Confirm your email address first.";
        if (m.contains("user already registered") || m.contains("username_taken")) return "This email or username is already in use.";
        if (m.contains("over_email_send_rate_limit") || m.contains("email rate limit"))
            return "Email limit reached. Wait a while or configure custom SMTP.";
        if (m.contains("email_address_invalid") || m.contains("unable to validate email"))
            return "This email address is not accepted.";
        if (m.contains("weak_password") || m.contains("password should be"))
            return "Password is too weak. Use at least 6 characters.";
        if (m.contains("invalid_username")) return "Username must be 3-20 characters: a-z, 0-9, _.";
        if (m.contains("invalid_grant") || m.contains("refresh_token")) return "Your session expired. Please log in again.";
        if (m.contains("invalid_phone")) return "Invalid phone number.";
        if (m.contains("otp_expired") || m.contains("invalid_otp") || m.contains("expired"))
            return "The code is wrong or expired.";
        if (code == 429) return "Too many requests. Please wait a moment.";
        if (code >= 500) return "Vynk server error. Please try again.";
        if (m.length() > 0) return m;
        return "Request failed (" + code + ").";
    }
}
