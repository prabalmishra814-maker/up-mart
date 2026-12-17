-- Fix: Supabase forbids direct SQL DELETE FROM storage.objects (must use Storage API instead).
-- Run this in Supabase SQL Editor to update the affected Hidden Chat RPC functions.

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

CREATE OR REPLACE FUNCTION public.chat_purge_message(p_message_id uuid)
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

    SELECT conversation_id
    INTO v_conv_id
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
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT conversation_id, sender_id
    INTO v_conv_id, v_sender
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

ALTER TABLE public.user_profiles REPLICA IDENTITY FULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'user_profiles'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.user_profiles;
    END IF;
END $$;
