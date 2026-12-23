import { useMemo, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Megaphone, Send, Users } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Notice,
  SectionTitle,
  Select,
  SkeletonCard,
  Textarea,
} from '../../components/ui';
import { useToast } from '../../components/overlays';
import { queryKeys, useAdminNotices } from '../../hooks/queries';
import { adminSendNotice, errorMessage } from '../../lib/api';
import { formatTimestamp } from '../../lib/dates';
import type { Section } from '../../types';

/**
 * Admin notice composer and history. Sending a notice fans it out as an
 * in-app notification to every student in the chosen section (or every
 * student when no section is selected).
 */
export function AdminNoticesTab({ section, sections }: { section: Section; sections: Section[] }) {
  const { settings } = useAuth();
  const { toast } = useToast();
  const queryClient = useQueryClient();
  const noticesQuery = useAdminNotices();

  const [target, setTarget] = useState<string>(section.id);
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [lastResult, setLastResult] = useState<{ recipients: number; target: string } | null>(null);

  const sectionNames = useMemo(() => new Map(sections.map((item) => [item.id, item.name])), [sections]);

  const sendMutation = useMutation({
    mutationFn: () => adminSendNotice(title.trim(), body.trim(), target || null),
    onSuccess: async (result) => {
      const targetLabel = result.section_id ? sectionNames.get(result.section_id) ?? 'the selected section' : 'all students';
      setTitle('');
      setBody('');
      setError(null);
      setLastResult({ recipients: result.recipients, target: targetLabel });
      toast(
        result.recipients > 0
          ? `Notice sent to ${result.recipients} ${result.recipients === 1 ? 'student' : 'students'} in ${targetLabel}.`
          : `Notice saved, but there are no students in ${targetLabel} yet.`,
        result.recipients > 0 ? 'success' : 'info',
      );
      await queryClient.invalidateQueries({ queryKey: queryKeys.adminNotices });
    },
    onError: (err) => {
      setLastResult(null);
      setError(errorMessage(err, 'Could not send the notice.'));
    },
  });

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setLastResult(null);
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

  const notices = noticesQuery.data ?? [];

  return (
    <div className="space-y-8">
      <section aria-labelledby="admin-notice-composer-heading">
        <SectionTitle
          id="admin-notice-composer-heading"
          title="Send a notice"
          subtitle="Students get it in Alerts right away - and on their devices if push is on. Choose one section or every student."
        />
        <Card className="p-5 sm:p-6">
          <form onSubmit={handleSubmit} noValidate className="space-y-4">
            <div className="flex items-center gap-3">
              <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-accent-soft text-accent">
                <Megaphone aria-hidden className="size-5" />
              </span>
              <div>
                <p className="font-semibold text-ink">New admin notice</p>
                <p className="text-sm text-muted">Sent from the admin console to student accounts only.</p>
              </div>
            </div>

            {error ? (
              <Notice tone="danger" role="alert">
                {error}
              </Notice>
            ) : null}
            {lastResult ? (
              <Notice tone="accent" role="status">
                {lastResult.recipients > 0
                  ? `Notice delivered to ${lastResult.recipients} ${lastResult.recipients === 1 ? 'student' : 'students'} in ${lastResult.target}. It is now in their Alerts.`
                  : `Notice saved, but there are no students in ${lastResult.target} to notify yet.`}
              </Notice>
            ) : null}

            <Field label="Send to" htmlFor="admin-notice-target" hint="A section notice reaches students in that section; all students reaches everyone with a student account.">
              <Select id="admin-notice-target" value={target} onChange={(event) => setTarget(event.target.value)} className="sm:max-w-sm">
                <option value="">All students (every section)</option>
                {sections.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.name} - Year {item.year} - {item.department}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Title" htmlFor="admin-notice-title">
              <Input
                id="admin-notice-title"
                value={title}
                onChange={(event) => setTitle(event.target.value)}
                maxLength={120}
                placeholder="College closed tomorrow"
                autoComplete="off"
                required
              />
            </Field>
            <Field
              label="Message"
              htmlFor="admin-notice-body"
              hint={`${body.trim().length}/1000 characters. Include the date, period or room if it matters.`}
            >
              <Textarea
                id="admin-notice-body"
                value={body}
                onChange={(event) => setBody(event.target.value)}
                maxLength={1000}
                rows={4}
                placeholder="Classes are cancelled tomorrow because of the college holiday. Regular classes resume on Wednesday."
                required
              />
            </Field>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <p className="text-xs text-muted">Delivered as an in-app notification; representative accounts are not notified.</p>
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

      <section aria-labelledby="admin-notice-history-heading">
        <SectionTitle id="admin-notice-history-heading" title="Sent notices" subtitle="Every notice sent from the admin console, newest first." />
        {noticesQuery.isLoading ? (
          <SkeletonCard lines={3} />
        ) : noticesQuery.isError ? (
          <ErrorState message="Notice history could not be loaded." onRetry={() => void noticesQuery.refetch()} />
        ) : notices.length === 0 ? (
          <Card>
            <EmptyState
              icon={Megaphone}
              title="No admin notices sent yet"
              description="Your first notice will appear here and in every targeted student's Alerts."
            />
          </Card>
        ) : (
          <Card>
            <ul className="divide-y divide-line">
              {notices.map((notice) => (
                <li key={notice.id} className="px-4 py-4 sm:px-5">
                  <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                    <div className="min-w-0">
                      <p className="font-semibold text-ink">{notice.title}</p>
                      <p className="mt-1 text-xs text-muted">{formatTimestamp(notice.created_at, settings.timezone)}</p>
                    </div>
                    <Badge tone={notice.section_id ? 'accent' : 'neutral'} className="inline-flex items-center gap-1">
                      <Users aria-hidden className="size-3" />
                      {notice.section_id ? sectionNames.get(notice.section_id) ?? 'Section' : 'All students'}
                    </Badge>
                  </div>
                  <p className="mt-2 text-sm leading-relaxed whitespace-pre-wrap text-ink-2">{notice.body}</p>
                </li>
              ))}
            </ul>
          </Card>
        )}
      </section>
    </div>
  );
}
