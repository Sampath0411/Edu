import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Megaphone, Send } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Notice,
  SectionTitle,
  SkeletonCard,
  Textarea,
} from '../../components/ui';
import { useToast } from '../../components/overlays';
import { queryKeys, useSectionNotices } from '../../hooks/queries';
import { errorMessage, repSendNotice } from '../../lib/api';
import { formatTimestamp } from '../../lib/dates';

/**
 * Notice composer for CR/LR accounts. Sending a notice fans it out as an
 * in-app notification to every current student in the representative's section.
 */
export function SectionNotices({ sectionId }: { sectionId: string }) {
  const { profile, settings } = useAuth();
  const { toast } = useToast();
  const queryClient = useQueryClient();
  const noticesQuery = useSectionNotices(sectionId);

  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [lastSent, setLastSent] = useState<number | null>(null);

  const sendMutation = useMutation({
    mutationFn: () => repSendNotice(title.trim(), body.trim()),
    onSuccess: async (result) => {
      setTitle('');
      setBody('');
      setError(null);
      setLastSent(result.recipients);
      toast(
        result.recipients > 0
          ? `Notice sent to ${result.recipients} ${result.recipients === 1 ? 'student' : 'students'}.`
          : 'Notice saved, but your section has no students yet.',
        result.recipients > 0 ? 'success' : 'info',
      );
      await queryClient.invalidateQueries({ queryKey: queryKeys.notices(sectionId) });
    },
    onError: (err) => {
      setLastSent(null);
      setError(errorMessage(err, 'Could not send the notice.'));
    },
  });

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setLastSent(null);
    const cleanTitle = title.trim();
    const cleanBody = body.trim();
    if (cleanTitle.length < 3 || cleanTitle.length > 120) {
      setError('Notice title must be 3-120 characters.');
      return;
    }
    if (cleanBody.length < 3 || cleanBody.length > 1000) {
      setError('Notice message must be 3-1000 characters.');
      return;
    }
    sendMutation.mutate();
  }

  return (
    <div className="space-y-8">
      <section aria-labelledby="notice-composer-heading">
        <SectionTitle
          id="notice-composer-heading"
          title="Send a notice"
          subtitle="Every student in your section gets it in Alerts right away - and on their devices if push is on."
        />
        <Card className="p-5 sm:p-6">
          <form onSubmit={handleSubmit} noValidate className="space-y-4">
            <div className="flex items-center gap-3">
              <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-accent-soft text-accent">
                <Megaphone aria-hidden className="size-5" />
              </span>
              <div>
                <p className="font-semibold text-ink">New notice</p>
                <p className="text-sm text-muted">Only students in your section receive it.</p>
              </div>
            </div>

            {error ? (
              <Notice tone="danger" role="alert">
                {error}
              </Notice>
            ) : null}
            {lastSent !== null ? (
              <Notice tone="accent" role="status">
                {lastSent > 0
                  ? `Notice delivered to ${lastSent} ${lastSent === 1 ? 'student' : 'students'}. It is now in their Alerts.`
                  : 'Notice saved, but your section has no students to notify yet.'}
              </Notice>
            ) : null}

            <Field label="Title" htmlFor="notice-title">
              <Input
                id="notice-title"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                maxLength={120}
                placeholder="Class cancelled tomorrow"
                autoComplete="off"
                required
              />
            </Field>
            <Field
              label="Message"
              htmlFor="notice-body"
              hint={`${body.trim().length}/1000 characters. Include the date, period or room if it matters.`}
            >
              <Textarea
                id="notice-body"
                value={body}
                onChange={(e) => setBody(e.target.value)}
                maxLength={1000}
                rows={4}
                placeholder="Period 2 (Operating Systems) is cancelled on Monday because the faculty is on leave."
                required
              />
            </Field>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <p className="text-xs text-muted">
                Sent from your {profile?.role === 'lr' ? 'LR' : 'CR'} account. Students see it under Alerts.
              </p>
              <Button
                type="submit"
                icon={Send}
                loading={sendMutation.isPending}
                disabled={title.trim().length < 3 || body.trim().length < 3}
              >
                Send notice
              </Button>
            </div>
          </form>
        </Card>
      </section>

      <section aria-labelledby="recent-notices-heading">
        <SectionTitle id="recent-notices-heading" title="Recent notices" subtitle="What your section has been sent recently." />
        {noticesQuery.isLoading ? (
          <SkeletonCard lines={3} />
        ) : noticesQuery.isError ? (
          <ErrorState message="Recent notices could not be loaded." onRetry={() => void noticesQuery.refetch()} />
        ) : (noticesQuery.data ?? []).length === 0 ? (
          <Card>
            <EmptyState
              icon={Megaphone}
              title="No notices sent yet"
              description="Your first notice will appear here and in every student's Alerts."
            />
          </Card>
        ) : (
          <Card>
            <ul className="divide-y divide-line">
              {(noticesQuery.data ?? []).map((notice) => (
                <li key={notice.id} className="px-4 py-4 sm:px-5">
                  <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1">
                    <p className="font-semibold text-ink">{notice.title}</p>
                    <p className="text-xs text-muted">
                      {formatTimestamp(notice.created_at, settings.timezone)}
                      {notice.author_id === profile?.id ? ' - You' : ''}
                    </p>
                  </div>
                  <p className="mt-1.5 text-sm leading-relaxed whitespace-pre-wrap text-ink-2">{notice.body}</p>
                </li>
              ))}
            </ul>
          </Card>
        )}
      </section>
    </div>
  );
}
