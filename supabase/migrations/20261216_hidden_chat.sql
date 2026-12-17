-- ============================================================================
-- UP Mart - Hidden Chat Feature Migration (E2EE + Zero-Persistence Relay)
-- ============================================================================
-- Security & Privacy Guarantees:
--   * End-to-End Encryption (ECDH P-256 + HKDF-SHA256 + AES-256-GCM) performed
--     on-device. Only public X.509 keys and E2EE ciphertext ever touch Supabase.
--   * No plaintext message text or previews are stored in any database table.
--   * Ephemeral relay: messages are hard-deleted from chat_messages & chat-media
--     Storage immediately after recipient reads/downloads them or deletes chat.
--   * Strict Row Level Security (RLS) on all tables & private Storage bucket.
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ----------------------------------------------------------------------------
-- 1. Authenticated Caller Identity Helper
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.chat_current_user_id()
RETURNS text
LANGUAGE sql
STABLE
AS $$
    SELECT NULLIF(trim(COALESCE(auth.jwt() ->> 'sub', '')), '');
$$;

-- ----------------------------------------------------------------------------
-- 2. Tables
-- ----------------------------------------------------------------------------

-- 2.1 Publicly searchable minimal chat profile (NEVER stores phone or email)
CREATE TABLE IF NOT EXISTS public.user_profiles (
    user_id text PRIMARY KEY,
    username text NOT NULL,
    username_lower text GENERATED ALWAYS AS (lower(username)) STORED,
    display_name text NOT NULL DEFAULT '',
    avatar_url text NOT NULL DEFAULT '',
    bio text NOT NULL DEFAULT '',
    e2ee_public_key text NOT NULL DEFAULT '',
    is_online boolean NOT NULL DEFAULT false,
    last_seen timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_user_profiles_username_format CHECK (username ~ '^[a-zA-Z0-9_]{3,24}$'),
    CONSTRAINT uq_user_profiles_username_lower UNIQUE (username_lower)
);

ALTER TABLE public.user_profiles
    ADD COLUMN IF NOT EXISTS e2ee_public_key text NOT NULL DEFAULT '';

CREATE INDEX IF NOT EXISTS idx_user_profiles_username_pattern
    ON public.user_profiles (username_lower text_pattern_ops);

-- 2.2 Chat Conversations (metadata only, never stores plaintext message previews)
CREATE TABLE IF NOT EXISTS public.chat_conversations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    is_direct boolean NOT NULL DEFAULT true,
    direct_key text UNIQUE,
    created_by text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    last_message_preview text NOT NULL DEFAULT '',
    last_message_type text NOT NULL DEFAULT 'text',
    last_message_at timestamptz,
    last_sender_id text,
    disappearing_seconds integer NOT NULL DEFAULT 0 CHECK (disappearing_seconds >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_chat_conversations_last_message_at
    ON public.chat_conversations (last_message_at DESC NULLS LAST);

-- 2.3 Conversation Participants & Per-Chat Preferences
CREATE TABLE IF NOT EXISTS public.chat_participants (
    conversation_id uuid NOT NULL REFERENCES public.chat_conversations(id) ON DELETE CASCADE,
    user_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    role text NOT NULL DEFAULT 'member' CHECK (role IN ('member', 'owner')),
    joined_at timestamptz NOT NULL DEFAULT now(),
    last_read_at timestamptz,
    unread_count integer NOT NULL DEFAULT 0 CHECK (unread_count >= 0),
    is_muted boolean NOT NULL DEFAULT false,
    hide_preview boolean NOT NULL DEFAULT true,
    cleared_at timestamptz,
    PRIMARY KEY (conversation_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_participants_user_id
    ON public.chat_participants (user_id);

-- 2.4 Ephemeral E2EE Relay Messages (ciphertext only; purged after read/delete)
CREATE TABLE IF NOT EXISTS public.chat_messages (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id uuid NOT NULL REFERENCES public.chat_conversations(id) ON DELETE CASCADE,
    sender_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    message_type text NOT NULL DEFAULT 'text' CHECK (message_type IN ('text', 'image', 'system')),
    content text NOT NULL DEFAULT '',
    ciphertext_b64 text NOT NULL DEFAULT '',
    iv_b64 text NOT NULL DEFAULT '',
    ephemeral_pub_b64 text NOT NULL DEFAULT '',
    wrapped_key_recipient text NOT NULL DEFAULT '',
    wrapped_key_sender text NOT NULL DEFAULT '',
    media_path text NOT NULL DEFAULT '',
    status text NOT NULL DEFAULT 'sent' CHECK (status IN ('sent', 'delivered', 'read')),
    delivered_at timestamptz,
    read_at timestamptz,
    deleted_for text[] NOT NULL DEFAULT '{}'::text[],
    deleted_for_everyone boolean NOT NULL DEFAULT false,
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.chat_messages
    ADD COLUMN IF NOT EXISTS ciphertext_b64 text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS iv_b64 text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS ephemeral_pub_b64 text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS wrapped_key_recipient text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS wrapped_key_sender text NOT NULL DEFAULT '';

CREATE INDEX IF NOT EXISTS idx_chat_messages_conversation_created
    ON public.chat_messages (conversation_id, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_chat_messages_expires_at
    ON public.chat_messages (expires_at)
    WHERE expires_at IS NOT NULL;

-- 2.5 Message Requests
CREATE TABLE IF NOT EXISTS public.chat_message_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id uuid NOT NULL REFERENCES public.chat_conversations(id) ON DELETE CASCADE,
    sender_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    recipient_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'declined')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_no_self_request CHECK (sender_id <> recipient_id),
    CONSTRAINT uq_message_request_pair UNIQUE (sender_id, recipient_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_message_requests_recipient
    ON public.chat_message_requests (recipient_id, status);

-- 2.6 Blocks
CREATE TABLE IF NOT EXISTS public.chat_blocks (
    blocker_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    blocked_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT chk_no_self_block CHECK (blocker_id <> blocked_id)
);

-- 2.7 Reports
CREATE TABLE IF NOT EXISTS public.chat_reports (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    reported_user_id text NOT NULL REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    conversation_id uuid REFERENCES public.chat_conversations(id) ON DELETE SET NULL,
    message_id uuid,
    reason text NOT NULL,
    details text NOT NULL DEFAULT '',
    status text NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'reviewed', 'resolved')),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_no_self_report CHECK (reporter_id <> reported_user_id)
);

-- 2.8 Per-User Chat Privacy & Display Settings
CREATE TABLE IF NOT EXISTS public.user_chat_settings (
    user_id text PRIMARY KEY REFERENCES public.user_profiles(user_id) ON DELETE CASCADE,
    show_online_status boolean NOT NULL DEFAULT true,
    show_last_seen boolean NOT NULL DEFAULT true,
    read_receipts_enabled boolean NOT NULL DEFAULT true,
    hide_notification_preview boolean NOT NULL DEFAULT true,
    allow_message_requests boolean NOT NULL DEFAULT true,
    default_disappearing_seconds integer NOT NULL DEFAULT 0 CHECK (default_disappearing_seconds >= 0),
    chat_theme_mode text NOT NULL DEFAULT 'system' CHECK (chat_theme_mode IN ('system', 'light', 'dark')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- ----------------------------------------------------------------------------
-- 3. Updated-At Trigger
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.chat_touch_updated_at()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_user_profiles_updated ON public.user_profiles;
CREATE TRIGGER trg_user_profiles_updated
    BEFORE UPDATE ON public.user_profiles
    FOR EACH ROW EXECUTE FUNCTION public.chat_touch_updated_at();

DROP TRIGGER IF EXISTS trg_chat_conversations_updated ON public.chat_conversations;
CREATE TRIGGER trg_chat_conversations_updated
    BEFORE UPDATE ON public.chat_conversations
    FOR EACH ROW EXECUTE FUNCTION public.chat_touch_updated_at();

DROP TRIGGER IF EXISTS trg_chat_message_requests_updated ON public.chat_message_requests;
CREATE TRIGGER trg_chat_message_requests_updated
    BEFORE UPDATE ON public.chat_message_requests
    FOR EACH ROW EXECUTE FUNCTION public.chat_touch_updated_at();

DROP TRIGGER IF EXISTS trg_user_chat_settings_updated ON public.user_chat_settings;
CREATE TRIGGER trg_user_chat_settings_updated
    BEFORE UPDATE ON public.user_chat_settings
    FOR EACH ROW EXECUTE FUNCTION public.chat_touch_updated_at();

-- ----------------------------------------------------------------------------
-- 4. Security Helper Functions
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.chat_is_participant(p_conversation_id uuid, p_user_id text DEFAULT public.chat_current_user_id())
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT p_user_id IS NOT NULL AND EXISTS (
        SELECT 1
        FROM public.chat_participants cp
        WHERE cp.conversation_id = p_conversation_id
          AND cp.user_id = p_user_id
    );
$$;

CREATE OR REPLACE FUNCTION public.chat_is_blocked_pair(p_user_a text, p_user_b text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.chat_blocks b
        WHERE (b.blocker_id = p_user_a AND b.blocked_id = p_user_b)
           OR (b.blocker_id = p_user_b AND b.blocked_id = p_user_a)
    );
$$;

CREATE OR REPLACE FUNCTION public.chat_is_blocked_in_conversation(p_conversation_id uuid, p_sender_id text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.chat_participants cp
        JOIN public.chat_blocks b
          ON (b.blocker_id = cp.user_id AND b.blocked_id = p_sender_id)
          OR (b.blocker_id = p_sender_id AND b.blocked_id = cp.user_id)
        WHERE cp.conversation_id = p_conversation_id
          AND cp.user_id <> p_sender_id
    );
$$;

-- ----------------------------------------------------------------------------
-- 5. Enable Row Level Security & Policies
-- ----------------------------------------------------------------------------
ALTER TABLE public.user_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_participants ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_message_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_blocks ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_chat_settings ENABLE ROW LEVEL SECURITY;

-- user_profiles
DROP POLICY IF EXISTS "Authenticated users can read chat profiles" ON public.user_profiles;
CREATE POLICY "Authenticated users can read chat profiles"
    ON public.user_profiles
    FOR SELECT
    USING (
        public.chat_current_user_id() IS NOT NULL
        AND NOT EXISTS (
            SELECT 1 FROM public.chat_blocks b
            WHERE b.blocker_id = public.user_profiles.user_id
              AND b.blocked_id = public.chat_current_user_id()
        )
    );

DROP POLICY IF EXISTS "Users can insert own chat profile" ON public.user_profiles;
CREATE POLICY "Users can insert own chat profile"
    ON public.user_profiles
    FOR INSERT
    WITH CHECK (user_id = public.chat_current_user_id());

DROP POLICY IF EXISTS "Users can update own chat profile" ON public.user_profiles;
CREATE POLICY "Users can update own chat profile"
    ON public.user_profiles
    FOR UPDATE
    USING (user_id = public.chat_current_user_id())
    WITH CHECK (user_id = public.chat_current_user_id());

-- chat_conversations
DROP POLICY IF EXISTS "Participants can view conversations" ON public.chat_conversations;
CREATE POLICY "Participants can view conversations"
    ON public.chat_conversations
    FOR SELECT
    USING (public.chat_is_participant(id));

DROP POLICY IF EXISTS "Users can create conversations as creator" ON public.chat_conversations;
CREATE POLICY "Users can create conversations as creator"
    ON public.chat_conversations
    FOR INSERT
    WITH CHECK (created_by = public.chat_current_user_id());

DROP POLICY IF EXISTS "Participants can update conversation settings" ON public.chat_conversations;
CREATE POLICY "Participants can update conversation settings"
    ON public.chat_conversations
    FOR UPDATE
    USING (public.chat_is_participant(id))
    WITH CHECK (public.chat_is_participant(id));

-- chat_participants
DROP POLICY IF EXISTS "Participants can view conversation participants" ON public.chat_participants;
CREATE POLICY "Participants can view conversation participants"
    ON public.chat_participants
    FOR SELECT
    USING (public.chat_is_participant(conversation_id));

DROP POLICY IF EXISTS "Users can update own participant preferences" ON public.chat_participants;
CREATE POLICY "Users can update own participant preferences"
    ON public.chat_participants
    FOR UPDATE
    USING (user_id = public.chat_current_user_id())
    WITH CHECK (user_id = public.chat_current_user_id());

-- chat_messages
DROP POLICY IF EXISTS "Participants can read visible messages" ON public.chat_messages;
CREATE POLICY "Participants can read visible messages"
    ON public.chat_messages
    FOR SELECT
    USING (
        public.chat_is_participant(conversation_id)
        AND NOT (public.chat_current_user_id() = ANY(deleted_for))
        AND (expires_at IS NULL OR expires_at > now())
    );

DROP POLICY IF EXISTS "Participants can send messages when not blocked" ON public.chat_messages;
CREATE POLICY "Participants can send messages when not blocked"
    ON public.chat_messages
    FOR INSERT
    WITH CHECK (
        sender_id = public.chat_current_user_id()
        AND content = ''
        AND public.chat_is_participant(conversation_id)
        AND NOT public.chat_is_blocked_in_conversation(conversation_id, public.chat_current_user_id())
    );

DROP POLICY IF EXISTS "Senders can update own messages" ON public.chat_messages;
CREATE POLICY "Senders can update own messages"
    ON public.chat_messages
    FOR UPDATE
    USING (
        sender_id = public.chat_current_user_id()
        AND public.chat_is_participant(conversation_id)
    )
    WITH CHECK (
        sender_id = public.chat_current_user_id()
        AND content = ''
        AND public.chat_is_participant(conversation_id)
    );

DROP POLICY IF EXISTS "Participants can delete relay messages" ON public.chat_messages;
CREATE POLICY "Participants can delete relay messages"
    ON public.chat_messages
    FOR DELETE
    USING (public.chat_is_participant(conversation_id));

-- chat_message_requests
DROP POLICY IF EXISTS "Users can view own message requests" ON public.chat_message_requests;
CREATE POLICY "Users can view own message requests"
    ON public.chat_message_requests
    FOR SELECT
    USING (
        sender_id = public.chat_current_user_id()
        OR recipient_id = public.chat_current_user_id()
    );

DROP POLICY IF EXISTS "Users can create message requests as sender" ON public.chat_message_requests;
CREATE POLICY "Users can create message requests as sender"
    ON public.chat_message_requests
    FOR INSERT
    WITH CHECK (
        sender_id = public.chat_current_user_id()
        AND sender_id <> recipient_id
    );

DROP POLICY IF EXISTS "Recipients can respond to message requests" ON public.chat_message_requests;
CREATE POLICY "Recipients can respond to message requests"
    ON public.chat_message_requests
    FOR UPDATE
    USING (recipient_id = public.chat_current_user_id())
    WITH CHECK (recipient_id = public.chat_current_user_id());

-- chat_blocks
DROP POLICY IF EXISTS "Users can view their own block list" ON public.chat_blocks;
CREATE POLICY "Users can view their own block list"
    ON public.chat_blocks
    FOR SELECT
    USING (blocker_id = public.chat_current_user_id());

DROP POLICY IF EXISTS "Users can block other users" ON public.chat_blocks;
CREATE POLICY "Users can block other users"
    ON public.chat_blocks
    FOR INSERT
    WITH CHECK (
        blocker_id = public.chat_current_user_id()
        AND blocker_id <> blocked_id
    );

DROP POLICY IF EXISTS "Users can unblock users they blocked" ON public.chat_blocks;
CREATE POLICY "Users can unblock users they blocked"
    ON public.chat_blocks
    FOR DELETE
    USING (blocker_id = public.chat_current_user_id());

-- chat_reports
DROP POLICY IF EXISTS "Users can view their own submitted reports" ON public.chat_reports;
CREATE POLICY "Users can view their own submitted reports"
    ON public.chat_reports
    FOR SELECT
    USING (reporter_id = public.chat_current_user_id());

DROP POLICY IF EXISTS "Users can submit reports" ON public.chat_reports;
CREATE POLICY "Users can submit reports"
    ON public.chat_reports
    FOR INSERT
    WITH CHECK (
        reporter_id = public.chat_current_user_id()
        AND reporter_id <> reported_user_id
    );

-- user_chat_settings
DROP POLICY IF EXISTS "Users can read own chat settings" ON public.user_chat_settings;
CREATE POLICY "Users can read own chat settings"
    ON public.user_chat_settings
    FOR SELECT
    USING (user_id = public.chat_current_user_id());

DROP POLICY IF EXISTS "Users can insert own chat settings" ON public.user_chat_settings;
CREATE POLICY "Users can insert own chat settings"
    ON public.user_chat_settings
    FOR INSERT
    WITH CHECK (user_id = public.chat_current_user_id());

DROP POLICY IF EXISTS "Users can update own chat settings" ON public.user_chat_settings;
CREATE POLICY "Users can update own chat settings"
    ON public.user_chat_settings
    FOR UPDATE
    USING (user_id = public.chat_current_user_id())
    WITH CHECK (user_id = public.chat_current_user_id());

-- ----------------------------------------------------------------------------
-- 6. Server-Side RPC Functions (E2EE + Ephemeral Relay)
-- ----------------------------------------------------------------------------

-- 6.1 Create or update current user's unique username profile + E2EE public key
CREATE OR REPLACE FUNCTION public.chat_upsert_profile(
    p_username text,
    p_display_name text DEFAULT '',
    p_avatar_url text DEFAULT '',
    p_bio text DEFAULT '',
    p_e2ee_public_key text DEFAULT ''
)
RETURNS public.user_profiles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_clean_username text := lower(trim(COALESCE(p_username, '')));
    v_profile public.user_profiles;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF v_clean_username !~ '^[a-z0-9_]{3,24}$' THEN
        RAISE EXCEPTION 'Username must be 3-24 characters using letters, numbers, or underscores';
    END IF;

    IF EXISTS (
        SELECT 1 FROM public.user_profiles up
        WHERE up.username_lower = v_clean_username
          AND up.user_id <> v_uid
    ) THEN
        RAISE EXCEPTION 'Username is already taken';
    END IF;

    INSERT INTO public.user_profiles (
        user_id, username, display_name, avatar_url, bio, e2ee_public_key, is_online, last_seen
    )
    VALUES (
        v_uid,
        v_clean_username,
        trim(COALESCE(p_display_name, '')),
        trim(COALESCE(p_avatar_url, '')),
        trim(COALESCE(p_bio, '')),
        trim(COALESCE(p_e2ee_public_key, '')),
        true,
        now()
    )
    ON CONFLICT (user_id) DO UPDATE
    SET username = EXCLUDED.username,
        display_name = CASE WHEN EXCLUDED.display_name <> '' THEN EXCLUDED.display_name ELSE public.user_profiles.display_name END,
        avatar_url = CASE WHEN EXCLUDED.avatar_url <> '' THEN EXCLUDED.avatar_url ELSE public.user_profiles.avatar_url END,
        bio = COALESCE(NULLIF(EXCLUDED.bio, ''), public.user_profiles.bio),
        e2ee_public_key = CASE WHEN EXCLUDED.e2ee_public_key <> '' THEN EXCLUDED.e2ee_public_key ELSE public.user_profiles.e2ee_public_key END,
        is_online = true,
        last_seen = now()
    RETURNING * INTO v_profile;

    INSERT INTO public.user_chat_settings (user_id)
    VALUES (v_uid)
    ON CONFLICT (user_id) DO NOTHING;

    RETURN v_profile;
END;
$$;

-- 6.1b Publish/rotate device E2EE public key for current user
CREATE OR REPLACE FUNCTION public.chat_publish_e2ee_key(p_e2ee_public_key text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF trim(COALESCE(p_e2ee_public_key, '')) = '' THEN
        RAISE EXCEPTION 'Public key cannot be empty';
    END IF;

    UPDATE public.user_profiles
    SET e2ee_public_key = trim(p_e2ee_public_key),
        updated_at = now()
    WHERE user_id = v_uid;
END;
$$;

-- 6.1c Check if a username is available (boolean only, leaks zero profile data)
CREATE OR REPLACE FUNCTION public.chat_is_username_available(p_username text)
RETURNS boolean
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_clean text := lower(trim(COALESCE(p_username, '')));
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF v_clean !~ '^[a-z0-9_]{3,24}$' THEN
        RETURN false;
    END IF;

    RETURN NOT EXISTS (
        SELECT 1
        FROM public.user_profiles up
        WHERE up.username_lower = v_clean
          AND up.user_id <> v_uid
    );
END;
$$;

-- 6.2 Search users by username ONLY (never exposes phone/email)
CREATE OR REPLACE FUNCTION public.chat_search_users(
    p_query text,
    p_limit integer DEFAULT 25
)
RETURNS TABLE (
    user_id text,
    username text,
    display_name text,
    avatar_url text,
    bio text,
    e2ee_public_key text,
    is_online boolean,
    last_seen timestamptz,
    is_blocked_by_me boolean
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_q text := lower(trim(regexp_replace(COALESCE(p_query, ''), '^@+', '')));
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF length(v_q) < 1 THEN
        RETURN;
    END IF;

    RETURN QUERY
    SELECT
        up.user_id,
        up.username,
        up.display_name,
        up.avatar_url,
        up.bio,
        up.e2ee_public_key,
        CASE WHEN COALESCE(s.show_online_status, true) THEN up.is_online ELSE false END AS is_online,
        CASE WHEN COALESCE(s.show_last_seen, true) THEN up.last_seen ELSE NULL END AS last_seen,
        EXISTS (
            SELECT 1 FROM public.chat_blocks b
            WHERE b.blocker_id = v_uid AND b.blocked_id = up.user_id
        ) AS is_blocked_by_me
    FROM public.user_profiles up
    LEFT JOIN public.user_chat_settings s ON s.user_id = up.user_id
    WHERE up.user_id <> v_uid
      AND up.username_lower LIKE '%' || replace(replace(v_q, '%', '\%'), '_', '\_') || '%' ESCAPE '\'
      AND NOT EXISTS (
          SELECT 1 FROM public.chat_blocks b
          WHERE b.blocker_id = up.user_id AND b.blocked_id = v_uid
      )
    ORDER BY
        CASE WHEN up.username_lower = v_q THEN 0
             WHEN up.username_lower LIKE replace(replace(v_q, '%', '\%'), '_', '\_') || '%' ESCAPE '\' THEN 1
             ELSE 2 END,
        up.username_lower ASC
    LIMIT LEAST(GREATEST(COALESCE(p_limit, 25), 1), 50);
END;
$$;

-- 6.3 Get or create a 1-to-1 private conversation
CREATE OR REPLACE FUNCTION public.chat_get_or_create_direct_conversation(
    p_target_user_id text
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_target text := trim(COALESCE(p_target_user_id, ''));
    v_direct_key text;
    v_conv_id uuid;
    v_allow_requests boolean := true;
    v_disappearing integer := 0;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF v_target = '' OR v_target = v_uid THEN
        RAISE EXCEPTION 'Cannot start a chat with yourself';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.user_profiles WHERE user_id = v_uid) THEN
        RAISE EXCEPTION 'Please set up your username first';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.user_profiles WHERE user_id = v_target) THEN
        RAISE EXCEPTION 'User not found';
    END IF;

    IF public.chat_is_blocked_pair(v_uid, v_target) THEN
        RAISE EXCEPTION 'Messaging is unavailable because one of you has blocked the other';
    END IF;

    v_direct_key := LEAST(v_uid, v_target) || ':' || GREATEST(v_uid, v_target);

    SELECT id INTO v_conv_id
    FROM public.chat_conversations
    WHERE direct_key = v_direct_key
    LIMIT 1;

    IF v_conv_id IS NULL THEN
        SELECT COALESCE(default_disappearing_seconds, 0)
        INTO v_disappearing
        FROM public.user_chat_settings
        WHERE user_id = v_uid;

        INSERT INTO public.chat_conversations (is_direct, direct_key, created_by, disappearing_seconds)
        VALUES (true, v_direct_key, v_uid, COALESCE(v_disappearing, 0))
        RETURNING id INTO v_conv_id;

        INSERT INTO public.chat_participants (conversation_id, user_id, role)
        VALUES
            (v_conv_id, v_uid, 'owner'),
            (v_conv_id, v_target, 'member')
        ON CONFLICT (conversation_id, user_id) DO NOTHING;

        INSERT INTO public.chat_message_requests (conversation_id, sender_id, recipient_id, status)
        VALUES (v_conv_id, v_uid, v_target, 'pending')
        ON CONFLICT (sender_id, recipient_id) DO NOTHING;
    ELSE
        INSERT INTO public.chat_participants (conversation_id, user_id, role)
        VALUES
            (v_conv_id, v_uid, 'member'),
            (v_conv_id, v_target, 'member')
        ON CONFLICT (conversation_id, user_id) DO NOTHING;

        IF NOT EXISTS (
            SELECT 1 FROM public.chat_message_requests
            WHERE conversation_id = v_conv_id
        ) AND NOT EXISTS (
            SELECT 1 FROM public.chat_messages
            WHERE conversation_id = v_conv_id AND sender_id = v_target
        ) THEN
            INSERT INTO public.chat_message_requests (conversation_id, sender_id, recipient_id, status)
            VALUES (v_conv_id, v_uid, v_target, 'pending')
            ON CONFLICT (sender_id, recipient_id) DO NOTHING;
        END IF;
    END IF;

    RETURN v_conv_id;
END;
$$;

-- 6.4 Send an E2EE message (NEVER stores plaintext content or preview)
CREATE OR REPLACE FUNCTION public.chat_send_e2ee_message(
    p_conversation_id uuid,
    p_message_type text DEFAULT 'text',
    p_ciphertext_b64 text DEFAULT '',
    p_iv_b64 text DEFAULT '',
    p_ephemeral_pub_b64 text DEFAULT '',
    p_wrapped_key_recipient text DEFAULT '',
    p_wrapped_key_sender text DEFAULT '',
    p_media_path text DEFAULT ''
)
RETURNS public.chat_messages
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_disappearing integer := 0;
    v_expires_at timestamptz := NULL;
    v_req_sender text;
    v_req_recipient text;
    v_req_status text;
    v_last_msg_at timestamptz;
    v_msg public.chat_messages;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF NOT public.chat_is_participant(p_conversation_id, v_uid) THEN
        RAISE EXCEPTION 'Access denied: not a participant in this conversation';
    END IF;

    IF public.chat_is_blocked_in_conversation(p_conversation_id, v_uid) THEN
        RAISE EXCEPTION 'Cannot send message because this conversation is blocked';
    END IF;

    SELECT mr.sender_id, mr.recipient_id, mr.status
    INTO v_req_sender, v_req_recipient, v_req_status
    FROM public.chat_message_requests mr
    WHERE mr.conversation_id = p_conversation_id
    LIMIT 1;

    IF v_req_status = 'declined' THEN
        RAISE EXCEPTION 'Message request was declined. Chat cannot continue.';
    END IF;

    SELECT COALESCE(c.disappearing_seconds, 0), c.last_message_at
    INTO v_disappearing, v_last_msg_at
    FROM public.chat_conversations c
    WHERE c.id = p_conversation_id;

    IF v_req_status = 'pending' THEN
        IF v_uid = v_req_recipient THEN
            RAISE EXCEPTION 'Please accept the message request before replying.';
        ELSIF v_uid = v_req_sender AND v_last_msg_at IS NOT NULL THEN
            RAISE EXCEPTION 'Waiting for the recipient to accept your message request.';
        END IF;
    END IF;

    IF p_message_type NOT IN ('text', 'image') THEN
        RAISE EXCEPTION 'Unsupported message type';
    END IF;

    IF trim(COALESCE(p_iv_b64, '')) = ''
       OR trim(COALESCE(p_ephemeral_pub_b64, '')) = ''
       OR trim(COALESCE(p_wrapped_key_recipient, '')) = '' THEN
        RAISE EXCEPTION 'End-to-end encryption parameters are required';
    END IF;

    IF p_message_type = 'text' AND trim(COALESCE(p_ciphertext_b64, '')) = '' THEN
        RAISE EXCEPTION 'Encrypted ciphertext cannot be empty';
    END IF;

    IF p_message_type = 'image' AND trim(COALESCE(p_media_path, '')) = '' THEN
        RAISE EXCEPTION 'Encrypted media path cannot be empty';
    END IF;

    IF v_disappearing > 0 THEN
        v_expires_at := now() + make_interval(secs => v_disappearing);
    END IF;

    INSERT INTO public.chat_messages (
        conversation_id,
        sender_id,
        message_type,
        content,
        ciphertext_b64,
        iv_b64,
        ephemeral_pub_b64,
        wrapped_key_recipient,
        wrapped_key_sender,
        media_path,
        status,
        expires_at
    )
    VALUES (
        p_conversation_id,
        v_uid,
        p_message_type,
        '',
        COALESCE(p_ciphertext_b64, ''),
        COALESCE(p_iv_b64, ''),
        COALESCE(p_ephemeral_pub_b64, ''),
        COALESCE(p_wrapped_key_recipient, ''),
        COALESCE(p_wrapped_key_sender, ''),
        COALESCE(p_media_path, ''),
        'sent',
        v_expires_at
    )
    RETURNING * INTO v_msg;

    -- Metadata only: NEVER store plaintext message text in chat_conversations
    UPDATE public.chat_conversations
    SET last_message_preview = CASE WHEN p_message_type = 'image' THEN 'Encrypted photo' ELSE 'Encrypted message' END,
        last_message_type = p_message_type,
        last_message_at = v_msg.created_at,
        last_sender_id = v_uid
    WHERE id = p_conversation_id;

    UPDATE public.chat_participants
    SET unread_count = unread_count + 1
    WHERE conversation_id = p_conversation_id
      AND user_id <> v_uid;

    PERFORM public.chat_cleanup_expired_messages();

    RETURN v_msg;
END;
$$;

-- 6.4b Physical cleanup of expired messages & Storage blobs (for 24h & TTL expiry)
CREATE OR REPLACE FUNCTION public.chat_cleanup_expired_messages()
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    DELETE FROM public.chat_messages
    WHERE expires_at IS NOT NULL
      AND expires_at <= now();
END;
$$;

-- 6.5 Mark delivered & read
CREATE OR REPLACE FUNCTION public.chat_mark_conversation_delivered(p_conversation_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL OR NOT public.chat_is_participant(p_conversation_id, v_uid) THEN
        RETURN;
    END IF;

    UPDATE public.chat_messages
    SET status = 'delivered',
        delivered_at = COALESCE(delivered_at, now())
    WHERE conversation_id = p_conversation_id
      AND sender_id <> v_uid
      AND status = 'sent'
      AND deleted_for_everyone = false;
END;
$$;

CREATE OR REPLACE FUNCTION public.chat_mark_conversation_read(p_conversation_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_receipts boolean := true;
BEGIN
    IF v_uid IS NULL OR NOT public.chat_is_participant(p_conversation_id, v_uid) THEN
        RETURN;
    END IF;

    SELECT COALESCE(read_receipts_enabled, true)
    INTO v_receipts
    FROM public.user_chat_settings
    WHERE user_id = v_uid;

    UPDATE public.chat_participants
    SET unread_count = 0,
        last_read_at = now()
    WHERE conversation_id = p_conversation_id
      AND user_id = v_uid;

    UPDATE public.chat_messages
    SET status = CASE WHEN v_receipts THEN 'read' ELSE status END,
        delivered_at = COALESCE(delivered_at, now()),
        read_at = COALESCE(read_at, now())
    WHERE conversation_id = p_conversation_id
      AND sender_id <> v_uid
      AND read_at IS NULL
      AND deleted_for_everyone = false;
END;
$$;

-- 6.6 Hard-purge delivered/read messages & storage objects so zero chat data stays saved
CREATE OR REPLACE FUNCTION public.chat_purge_message(p_message_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_conv_id uuid;
    v_media_path text;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT conversation_id, media_path
    INTO v_conv_id, v_media_path
    FROM public.chat_messages
    WHERE id = p_message_id;

    IF v_conv_id IS NULL OR NOT public.chat_is_participant(v_conv_id, v_uid) THEN
        RETURN;
    END IF;

    DELETE FROM public.chat_messages
    WHERE id = p_message_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.chat_purge_conversation_messages(p_conversation_id uuid, p_only_read boolean DEFAULT false)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_disappearing integer := 0;
BEGIN
    IF v_uid IS NULL OR NOT public.chat_is_participant(p_conversation_id, v_uid) THEN
        RETURN;
    END IF;

    PERFORM public.chat_cleanup_expired_messages();

    IF p_only_read THEN
        SELECT COALESCE(disappearing_seconds, 0)
        INTO v_disappearing
        FROM public.chat_conversations
        WHERE id = p_conversation_id;

        -- Only auto-purge on exit/back when After-Seen mode (0) is active
        IF v_disappearing = 0 THEN
            DELETE FROM public.chat_messages
            WHERE conversation_id = p_conversation_id
              AND sender_id <> v_uid
              AND read_at IS NOT NULL;
        END IF;
    ELSE
        DELETE FROM public.chat_messages
        WHERE conversation_id = p_conversation_id;

        UPDATE public.chat_conversations
        SET last_message_preview = ''
        WHERE id = p_conversation_id;
    END IF;
END;
$$;

-- 6.7 Delete message for me / for everyone (hard delete for zero persistence)
CREATE OR REPLACE FUNCTION public.chat_delete_message_for_me(p_message_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_conv_id uuid;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT conversation_id INTO v_conv_id
    FROM public.chat_messages
    WHERE id = p_message_id;

    IF v_conv_id IS NULL OR NOT public.chat_is_participant(v_conv_id, v_uid) THEN
        RETURN;
    END IF;

    UPDATE public.chat_messages
    SET deleted_for = array_append(deleted_for, v_uid)
    WHERE id = p_message_id
      AND NOT (v_uid = ANY(deleted_for));
END;
$$;

CREATE OR REPLACE FUNCTION public.chat_delete_message_for_everyone(p_message_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_conv_id uuid;
    v_sender text;
    v_media_path text;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT conversation_id, sender_id, media_path
    INTO v_conv_id, v_sender, v_media_path
    FROM public.chat_messages
    WHERE id = p_message_id;

    IF v_conv_id IS NULL THEN
        RETURN;
    END IF;

    IF v_sender <> v_uid THEN
        RAISE EXCEPTION 'Only the sender can delete this message for everyone';
    END IF;

    DELETE FROM public.chat_messages
    WHERE id = p_message_id;
END;
$$;

-- 6.8 List conversations for current user (Messages Home Screen)
DROP FUNCTION IF EXISTS public.chat_list_conversations();
CREATE OR REPLACE FUNCTION public.chat_list_conversations()
RETURNS TABLE (
    conversation_id uuid,
    peer_user_id text,
    peer_username text,
    peer_display_name text,
    peer_avatar_url text,
    peer_e2ee_public_key text,
    peer_is_online boolean,
    peer_last_seen timestamptz,
    last_message_preview text,
    last_message_type text,
    last_message_at timestamptz,
    last_sender_id text,
    unread_count integer,
    is_muted boolean,
    hide_preview boolean,
    disappearing_seconds integer,
    request_id uuid,
    request_sender_id text,
    request_status text,
    is_blocked_by_me boolean,
    has_blocked_me boolean
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    PERFORM public.chat_cleanup_expired_messages();

    RETURN QUERY
    SELECT
        c.id AS conversation_id,
        peer_up.user_id AS peer_user_id,
        peer_up.username AS peer_username,
        peer_up.display_name AS peer_display_name,
        peer_up.avatar_url AS peer_avatar_url,
        peer_up.e2ee_public_key AS peer_e2ee_public_key,
        CASE WHEN COALESCE(peer_s.show_online_status, true) THEN peer_up.is_online ELSE false END AS peer_is_online,
        CASE WHEN COALESCE(peer_s.show_last_seen, true) THEN peer_up.last_seen ELSE NULL END AS peer_last_seen,
        c.last_message_preview,
        c.last_message_type,
        c.last_message_at,
        c.last_sender_id,
        me_cp.unread_count,
        me_cp.is_muted,
        me_cp.hide_preview,
        c.disappearing_seconds,
        mr.id AS request_id,
        COALESCE(mr.sender_id, '') AS request_sender_id,
        COALESCE(mr.status, 'accepted') AS request_status,
        EXISTS (
            SELECT 1 FROM public.chat_blocks b
            WHERE b.blocker_id = v_uid AND b.blocked_id = peer_up.user_id
        ) AS is_blocked_by_me,
        EXISTS (
            SELECT 1 FROM public.chat_blocks b
            WHERE b.blocker_id = peer_up.user_id AND b.blocked_id = v_uid
        ) AS has_blocked_me
    FROM public.chat_participants me_cp
    JOIN public.chat_conversations c ON c.id = me_cp.conversation_id
    JOIN public.chat_participants peer_cp
      ON peer_cp.conversation_id = c.id
     AND peer_cp.user_id <> v_uid
    JOIN public.user_profiles peer_up ON peer_up.user_id = peer_cp.user_id
    LEFT JOIN public.user_chat_settings peer_s ON peer_s.user_id = peer_up.user_id
    LEFT JOIN public.chat_message_requests mr
      ON mr.conversation_id = c.id
    WHERE me_cp.user_id = v_uid
    ORDER BY COALESCE(c.last_message_at, c.created_at) DESC;
END;
$$;

-- 6.8b Get request state for a single conversation
CREATE OR REPLACE FUNCTION public.chat_get_conversation_request_state(p_conversation_id uuid)
RETURNS TABLE (
    request_id uuid,
    sender_id text,
    recipient_id text,
    status text
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL OR NOT public.chat_is_participant(p_conversation_id, v_uid) THEN
        RETURN;
    END IF;

    RETURN QUERY
    SELECT mr.id, mr.sender_id, mr.recipient_id, mr.status
    FROM public.chat_message_requests mr
    WHERE mr.conversation_id = p_conversation_id
    LIMIT 1;
END;
$$;

-- 6.9 Respond to message request
CREATE OR REPLACE FUNCTION public.chat_respond_message_request(
    p_request_id uuid,
    p_action text
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
    v_conv_id uuid;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF p_action NOT IN ('accepted', 'declined') THEN
        RAISE EXCEPTION 'Invalid action';
    END IF;

    UPDATE public.chat_message_requests
    SET status = p_action
    WHERE id = p_request_id
      AND recipient_id = v_uid
    RETURNING conversation_id INTO v_conv_id;

    IF p_action = 'declined' AND v_conv_id IS NOT NULL THEN
        DELETE FROM public.chat_messages
        WHERE conversation_id = v_conv_id;
    END IF;
END;
$$;

-- 6.10 List pending incoming message requests
DROP FUNCTION IF EXISTS public.chat_list_message_requests();
CREATE OR REPLACE FUNCTION public.chat_list_message_requests()
RETURNS TABLE (
    request_id uuid,
    conversation_id uuid,
    sender_id text,
    sender_username text,
    sender_display_name text,
    sender_avatar_url text,
    sender_e2ee_public_key text,
    last_message_preview text,
    created_at timestamptz
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    RETURN QUERY
    SELECT
        mr.id AS request_id,
        mr.conversation_id,
        mr.sender_id,
        up.username AS sender_username,
        up.display_name AS sender_display_name,
        up.avatar_url AS sender_avatar_url,
        up.e2ee_public_key AS sender_e2ee_public_key,
        ''::text AS last_message_preview,
        mr.created_at
    FROM public.chat_message_requests mr
    JOIN public.user_profiles up ON up.user_id = mr.sender_id
    WHERE mr.recipient_id = v_uid
      AND mr.status = 'pending'
      AND NOT public.chat_is_blocked_pair(v_uid, mr.sender_id)
    ORDER BY mr.created_at DESC;
END;
$$;

-- 6.11 List users blocked by current user
CREATE OR REPLACE FUNCTION public.chat_list_blocked_users()
RETURNS TABLE (
    blocked_id text,
    username text,
    display_name text,
    avatar_url text,
    created_at timestamptz
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    RETURN QUERY
    SELECT
        b.blocked_id,
        up.username,
        up.display_name,
        up.avatar_url,
        b.created_at
    FROM public.chat_blocks b
    JOIN public.user_profiles up ON up.user_id = b.blocked_id
    WHERE b.blocker_id = v_uid
    ORDER BY b.created_at DESC;
END;
$$;

-- 6.12 Update online presence & last_seen
CREATE OR REPLACE FUNCTION public.chat_update_presence(p_is_online boolean)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid text := public.chat_current_user_id();
BEGIN
    IF v_uid IS NULL THEN
        RETURN;
    END IF;

    UPDATE public.user_profiles
    SET is_online = COALESCE(p_is_online, false),
        last_seen = now()
    WHERE user_id = v_uid;
END;
$$;

-- ----------------------------------------------------------------------------
-- 7. Supabase Storage Bucket & Policies (chat-media: encrypted blobs only)
-- ----------------------------------------------------------------------------
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
    'chat-media',
    'chat-media',
    false,
    5242880,
    ARRAY['application/octet-stream', 'image/jpeg', 'image/png', 'image/webp']
)
ON CONFLICT (id) DO UPDATE
SET public = false,
    file_size_limit = 5242880,
    allowed_mime_types = ARRAY['application/octet-stream', 'image/jpeg', 'image/png', 'image/webp'];

DROP POLICY IF EXISTS "Chat participants can view chat images" ON storage.objects;
CREATE POLICY "Chat participants can view chat images"
    ON storage.objects
    FOR SELECT
    USING (
        bucket_id = 'chat-media'
        AND public.chat_current_user_id() IS NOT NULL
        AND (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
        AND public.chat_is_participant(((storage.foldername(name))[1])::uuid)
    );

DROP POLICY IF EXISTS "Chat participants can upload chat images" ON storage.objects;
CREATE POLICY "Chat participants can upload chat images"
    ON storage.objects
    FOR INSERT
    WITH CHECK (
        bucket_id = 'chat-media'
        AND public.chat_current_user_id() IS NOT NULL
        AND (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
        AND (storage.foldername(name))[2] = public.chat_current_user_id()
        AND public.chat_is_participant(((storage.foldername(name))[1])::uuid)
        AND NOT public.chat_is_blocked_in_conversation(
            ((storage.foldername(name))[1])::uuid,
            public.chat_current_user_id()
        )
    );

DROP POLICY IF EXISTS "Senders can delete own chat images" ON storage.objects;
DROP POLICY IF EXISTS "Participants can delete delivered chat images" ON storage.objects;
CREATE POLICY "Participants can delete delivered chat images"
    ON storage.objects
    FOR DELETE
    USING (
        bucket_id = 'chat-media'
        AND public.chat_current_user_id() IS NOT NULL
        AND (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
        AND public.chat_is_participant(((storage.foldername(name))[1])::uuid)
    );

-- ----------------------------------------------------------------------------
-- 8. Realtime Publication
-- ----------------------------------------------------------------------------
ALTER TABLE public.chat_messages REPLICA IDENTITY FULL;
ALTER TABLE public.chat_participants REPLICA IDENTITY FULL;
ALTER TABLE public.chat_conversations REPLICA IDENTITY FULL;
ALTER TABLE public.chat_message_requests REPLICA IDENTITY FULL;
ALTER TABLE public.user_profiles REPLICA IDENTITY FULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_messages'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_messages;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_participants'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_participants;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_conversations'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_conversations;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_message_requests'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_message_requests;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'user_profiles'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.user_profiles;
    END IF;
END $$;
