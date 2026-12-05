import * as Clipboard from "expo-clipboard";
import * as DocumentPicker from "expo-document-picker";
import { type Href, router, useLocalSearchParams } from "expo-router";
import { type ComponentRef, useEffect, useMemo, useRef, useState } from "react";
import { StyleSheet, TextInput, View } from "react-native";
import Animated from "react-native-reanimated";

import { useDbQuery } from "@/db/hooks";
import {
  createBookmark,
  createHighlight,
  createDir,
  createFolder,
  deleteBookmarks,
  deleteDir,
  getDir,
  deleteHighlight,
  findDuplicate,
  listTags,
} from "@/db/repo";
import {
  type CaptureDraft,
  extractUrl,
  hostOf,
  typeForFile,
} from "@/features/capture/normalize";
import { saveDraft } from "@/features/capture/save";
import { fileGlyph, formatBytes, textFileKind } from "@/features/files/kinds";
import { MarkdownView } from "@/features/notes/MarkdownView";
import { MarkdownWriter } from "@/features/notes/MarkdownWriter";
import { CollectionPicker, TagPicker } from "@/features/detail/Pickers";
import { folderSeed, glyphFor, hostSeed } from "@/features/stash/model";
import { useCollections } from "@/features/stash/queries";
import { batchFolderName } from "@/features/folders/model";
import { Switch } from "@/ui/Switch";
import { useSuggestions } from "@/features/suggest/useSuggestions";
import { savedOn } from "@/lib/format";
import { haptic } from "@/motion/haptics";
import { enterFade, enterRise, exitFade, reflow } from "@/motion/layout";
import { MorphingShape } from "@/shapes/MorphingShape";
import { useCapture } from "@/state/capture";
import { useAppTheme } from "@/theme/AppTheme";
import { collectionTones, withAlpha } from "@/theme/palette";
import { FONT_FAMILY, Type } from "@/theme/type";
import { Button } from "@/ui/Button";
import { ButtonGroup } from "@/ui/ButtonGroup";
import { Chip } from "@/ui/Chip";
import { Ico } from "@/ui/Ico";
import { IconButton } from "@/ui/IconButton";
import { PressableSurface } from "@/ui/PressableSurface";
import { SegmentedTabs } from "@/ui/SegmentedTabs";
import { Sheet, SheetScrollView } from "@/ui/Sheet";
import { SplitButton } from "@/ui/SplitButton";
import { Text } from "@/ui/Text";
import { TextField } from "@/ui/TextField";
import { keepUnlocked } from '@/features/lock/lock';
import { Input } from "@/ui/Input";

type Mode = "link" | "note" | "quote" | "file";
const MODES: { key: Mode; label: string }[] = [
  { key: "link", label: "Link" },
  { key: "note", label: "Note" },
  { key: "quote", label: "Quote" },
  { key: "file", label: "File" },
];
const SAVE_LABEL: Record<Mode, string> = {
  link: "Save link",
  note: "Save note",
  quote: "Save quote",
  file: "Upload",
};
const SAVED_HINT: Record<Mode, string> = {
  link: "Preview and reader copy are being prepared.",
  note: "Your Markdown note is ready to edit anytime.",
  quote: "Find it under Quotes on Home and in Library.",
  file: "Saved to your device, ready to open offline.",
};

type Saved = {
  mode: Mode;
  folderId: string | null;
  /** Items this save created (Undo deletes them). A link saved before is not among them. */
  bookmarkIds: string[];
  highlightIds: string[];
  viewId?: string;
  /** The link was already in the stash, saved at this time. */
  alreadySavedAt?: Date;
  /** Folder made for a batch of files ("Put them in a new folder"); Undo removes it too. */
  createdDirId?: string;
};

/**
 * Quick-save sheet (design: Capture). Opened by the + button, a share from another app, or
 * "Save to Stash" on selected text. Link / Note / File tabs, suggested tags, a collection
 * picker and a split Save button; then a success state with Undo.
 */
export default function CaptureScreen() {
  const params = useLocalSearchParams<{ folderId?: string; dirId?: string; mode?: Mode; paste?: string }>();
  const drafts = useCapture((s) => s.drafts);
  const clearDrafts = useCapture((s) => s.clear);
  const incoming = drafts[0];
  const highlightDraft = incoming?.kind === "highlight" ? incoming : null;

  const [mode, setMode] = useState<Mode>(() =>
    !incoming && (params.mode === "note" || params.mode === "quote" || params.mode === "file")
      ? params.mode
      : !incoming || incoming.kind === "highlight"
      ? "link"
      : incoming.type === "link"
        ? "link"
        : incoming.type === "text"
          ? "note"
          : "file",
  );
  const [url, setUrl] = useState(
    incoming?.kind === "bookmark" ? (incoming.url ?? "") : "",
  );
  const [title, setTitle] = useState(
    incoming?.kind === "bookmark" && incoming.type === "link"
      ? incoming.title
      : "",
  );
  const [noteTitle, setNoteTitle] = useState(
    incoming?.kind === "bookmark" && incoming.type === "text"
      ? incoming.title
      : "",
  );
  const [noteBody, setNoteBody] = useState(
    incoming?.kind === "bookmark" && incoming.type === "text"
      ? (incoming.content ?? "")
      : "",
  );
  const [quoteText, setQuoteText] = useState("");
  const [quoteSource, setQuoteSource] = useState("");
  const [files, setFiles] = useState<CaptureDraft[]>(() =>
    drafts.filter((d) => d.kind === "bookmark" && !!d.file),
  );
  const [folderId, setFolderId] = useState<string | null>(
    params.folderId || null,
  );
  // Home-screen widget "Paste link" (stash://capture?paste=1): fill the link from the
  // clipboard. Android only lets a focused window read it, so wait for the screen to settle.
  const pasteOnOpen = params.paste === "1" && !incoming;
  useEffect(() => {
    if (!pasteOnOpen) return;
    const t = setTimeout(() => {
      void Clipboard.getStringAsync().then((text) => {
        const link = extractUrl(text);
        if (link) setUrl((cur) => cur || link);
      });
    }, 350);
    return () => clearTimeout(t);
  }, [pasteOnOpen]);
  // Saving into a folder (Add on a folder page); several files can also get a new folder.
  const dirId = params.dirId || null;
  const [groupFiles, setGroupFiles] = useState(true);
  const [groupName, setGroupName] = useState("");
  const [tagIds, setTagIds] = useState<string[]>([]);
  const [picker, setPicker] = useState<"tags" | "folder" | null>(null);
  const [saved, setSaved] = useState<Saved | null>(null);
  const [busy, setBusy] = useState(false);

  // "View item": the sheet closes first, then this screen is replaced by the item (pushing
  // before the sheet's own back() would let that back() pop the item again).
  const viewAfterClose = useRef<string | null>(null);
  const dismiss = () => {
    clearDrafts();
    const next = viewAfterClose.current;
    if (next) router.replace(next as Href);
    else router.back();
  };

  return (
    <>
      {/* A note gets the whole screen: the sheet doesn't shrink when the keyboard opens. */}
      <Sheet
        accessibilityLabel="Save to Stash"
        onDismiss={dismiss}
        persistent
        fill={mode === "note" && !saved && !highlightDraft}
      >
        {(close) =>
          saved ? (
            <SavedView
              saved={saved}
              onUndo={async () => {
                haptic.cancel();
                await deleteBookmarks(saved.bookmarkIds);
                for (const id of saved.highlightIds) await deleteHighlight(id);
                if (saved.createdDirId) await deleteDir(saved.createdDirId);
                setSaved(null);
              }}
              onView={() => {
                if (saved.createdDirId)
                  viewAfterClose.current = `/folder/${saved.createdDirId}`;
                else if (saved.viewId)
                  viewAfterClose.current =
                    saved.mode === "note"
                      ? `/note/${saved.viewId}`
                      : saved.mode === "quote"
                        ? `/highlight/${saved.viewId}`
                        : `/item/${saved.viewId}`;
                close();
              }}
            />
          ) : (
            <CaptureForm
              {...{
                mode,
                setMode,
                url,
                setUrl,
                title,
                setTitle,
                noteTitle,
                setNoteTitle,
                noteBody,
                setNoteBody,
                quoteText,
                setQuoteText,
                quoteSource,
                setQuoteSource,
              }}
              {...{
                files,
                setFiles,
                folderId,
                setFolderId,
                dirId,
                groupFiles,
                setGroupFiles,
                groupName,
                setGroupName,
                tagIds,
                setTagIds,
                highlightDraft,
                busy,
              }}
              onPicker={setPicker}
              onCancel={() => {
                haptic.cancel();
                close();
              }}
              onSave={async () => {
                setBusy(true);
                try {
                  const result = await save({
                    mode,
                    url,
                    title,
                    noteTitle,
                    noteBody,
                    quoteText,
                    quoteSource,
                    files,
                    folderId,
                    dirId,
                    groupFiles,
                    groupName,
                    tagIds,
                    highlightDraft,
                  });
                  haptic.save();
                  clearDrafts();
                  setSaved(result);
                } finally {
                  setBusy(false);
                }
              }}
            />
          )
        }
      </Sheet>
      {picker === "folder" && (
        <CollectionPicker
          current={folderId}
          onPick={setFolderId}
          onDismiss={() => setPicker(null)}
        />
      )}
      {picker === "tags" && (
        <TagPicker
          selected={tagIds}
          onChange={setTagIds}
          onDismiss={() => setPicker(null)}
        />
      )}
    </>
  );
}

type SaveInput = {
  mode: Mode;
  url: string;
  title: string;
  noteTitle: string;
  noteBody: string;
  quoteText: string;
  quoteSource: string;
  files: CaptureDraft[];
  folderId: string | null;
  /** Folder (dirs) to save into, from a folder page's Add. */
  dirId: string | null;
  /** Several files: put them in a new folder named `groupName` (or a name made from them). */
  groupFiles: boolean;
  groupName: string;
  tagIds: string[];
  highlightDraft: Extract<CaptureDraft, { kind: "highlight" }> | null;
};

async function save(i: SaveInput): Promise<Saved> {
  const opts = { folderId: i.folderId, dirId: i.dirId, tagIds: i.tagIds };
  const out: Saved = {
    mode: i.mode,
    folderId: i.folderId,
    bookmarkIds: [],
    highlightIds: [],
  };
  if (i.highlightDraft) {
    const r = await saveDraft(i.highlightDraft, opts);
    out.highlightIds.push(r.id);
    return out;
  }
  if (i.mode === "link") {
    const link = extractUrl(i.url) ?? i.url.trim();
    const r = await saveDraft(
      {
        kind: "bookmark",
        type: "link",
        url: link,
        title: i.title.trim() || hostOf(link),
      },
      opts,
    );
    // A link saved before is reused, not created: Undo must never delete it.
    if (r.duplicate) out.alreadySavedAt = r.savedAt;
    else out.bookmarkIds.push(r.id);
    out.viewId = r.id;
  } else if (i.mode === "quote") {
    // A quote is a highlight with no item behind it; the source is a link or a name.
    const src = i.quoteSource.trim();
    const link = src ? extractUrl(src) : null;
    const id = await createHighlight({
      text: i.quoteText.trim(),
      ...(link ? { sourceUrl: link } : src ? { sourceTitle: src } : {}),
      tagIds: i.tagIds,
    });
    out.highlightIds.push(id);
    out.viewId = id;
  } else if (i.mode === "note") {
    const id = await createBookmark({
      type: "text",
      title: i.noteTitle.trim() || "Untitled note",
      content: i.noteBody,
      folderId: i.folderId,
      dirId: i.dirId,
      fetchStatus: "done",
      tagIds: i.tagIds,
    });
    out.bookmarkIds.push(id);
    out.viewId = id;
  } else {
    let fileOpts = opts;
    if (i.files.length > 1 && i.groupFiles) {
      // The new folder goes inside the folder being added to, in the chosen collection.
      out.createdDirId = await createDir({
        name: i.groupName.trim() || batchFolderName(fileNames(i.files)),
        parentId: i.dirId,
        collectionId: i.folderId,
      });
      fileOpts = { ...opts, dirId: out.createdDirId };
    }
    for (const f of i.files) {
      const r = await saveDraft(f, fileOpts);
      out.bookmarkIds.push(r.id);
      out.viewId = r.id;
    }
  }
  return out;
}

type FormProps = Omit<SaveInput, "mode"> & {
  mode: Mode;
  setMode: (m: Mode) => void;
  setUrl: (s: string) => void;
  setTitle: (s: string) => void;
  setNoteTitle: (s: string) => void;
  setNoteBody: (s: string) => void;
  setQuoteText: (s: string) => void;
  setQuoteSource: (s: string) => void;
  setFiles: (f: CaptureDraft[]) => void;
  setFolderId: (id: string | null) => void;
  setGroupFiles: (on: boolean) => void;
  setGroupName: (s: string) => void;
  setTagIds: (ids: string[]) => void;
  busy: boolean;
  onPicker: (p: "tags" | "folder") => void;
  onCancel: () => void;
  onSave: () => void;
};

/** Why Save can't run yet, in words for the user; null when it can. */
function missing(p: FormProps): string | null {
  if (p.highlightDraft) return null;
  switch (p.mode) {
    case "link":
      if (!p.url.trim()) return "Paste or type a link to save it.";
      return extractUrl(p.url) || /^\S+\.\S+$/.test(p.url.trim())
        ? null
        : "That doesn't look like a link. Try something like example.com.";
    case "note":
      return p.noteTitle.trim() || p.noteBody.trim()
        ? null
        : "Give the note a title or write something first.";
    case "quote":
      return p.quoteText.trim() ? null : "Type or paste the quote first.";
    case "file":
      return p.files.length ? null : "Pick a file, PDF or image first.";
  }
}

function CaptureForm(p: FormProps) {
  const { colors } = useAppTheme();
  const reason = missing(p);
  // The hint shows once Save was tried, and goes away as soon as the form is complete.
  const [tried, setTried] = useState(false);
  const showReason = tried && !!reason;
  const fill = p.mode === "note" && !p.highlightDraft;

  // Header and Save stay put; everything between scrolls, so with the keyboard up (the
  // sheet is capped above it) tags, collection and Save stay reachable.
  return (
    <View style={fill ? { flex: 1 } : { flexShrink: 1 }}>
      <View
        style={{
          flexDirection: "row",
          alignItems: "center",
          justifyContent: "space-between",
          paddingHorizontal: 8,
          paddingBottom: 12,
        }}
      >
        <Text variant="headlineSmallEmphasized" accessibilityRole="header">
          {p.highlightDraft ? "Save highlight" : "Save to Stash"}
        </Text>
        <Button
          label="Cancel"
          variant="outlined"
          size="s"
          height={44}
          onPress={p.onCancel}
        />
      </View>

      <SheetScrollView style={fill ? { flexGrow: 1 } : undefined}>
        {p.highlightDraft ? (
          <View
            style={{
              borderRadius: 24,
              padding: 16,
              backgroundColor: colors.tertiaryContainer,
            }}
          >
            <Ico
              name="formatQuote"
              size={24}
              color={colors.onTertiaryContainer}
            />
            <Text
              variant="quote"
              color="onTertiaryContainer"
              numberOfLines={6}
              style={{ marginTop: 4 }}
            >
              {p.highlightDraft.text}
            </Text>
          </View>
        ) : (
          <>
            <View>
              <SegmentedTabs
                items={MODES}
                value={p.mode}
                onChange={(m) => {
                  setTried(false);
                  p.setMode(m);
                }}
                accessibilityLabel="What to save"
                track={colors.surface}
              />
            </View>
            <Animated.View
              key={p.mode}
              entering={enterFade}
              exiting={exitFade}
              layout={reflow}
            >
              {p.mode === "link" && <LinkFields {...p} />}
              {p.mode === "note" && <NoteFields {...p} />}
              {p.mode === "quote" && <QuoteFields {...p} />}
              {p.mode === "file" && <FileFields {...p} />}
            </Animated.View>
          </>
        )}

        {(p.mode === "link" || p.mode === "quote" || p.highlightDraft) && (
          <TagRow {...p} />
        )}
        {/* Quotes live with highlights, which have tags but no collection. */}
        {p.mode !== "quote" && !p.highlightDraft && (
          <CollectionRow
            folderId={p.folderId}
            setFolderId={p.setFolderId}
            onMore={() => p.onPicker("folder")}
          />
        )}

        {showReason && (
          <Animated.View
            entering={enterFade}
            exiting={exitFade}
            accessibilityLiveRegion="polite"
            style={{
              flexDirection: "row",
              alignItems: "center",
              gap: 10,
              marginTop: 16,
              paddingHorizontal: 16,
              paddingVertical: 12,
              borderRadius: 20,
              backgroundColor: colors.errorContainer,
            }}
          >
            <Ico name="info" size={20} color={colors.onErrorContainer} />
            <Text variant="bodyMedium" color={colors.onErrorContainer} style={{ flex: 1 }}>
              {reason}
            </Text>
          </Animated.View>
        )}
      </SheetScrollView>

      <Animated.View layout={reflow} style={{ marginTop: showReason ? 12 : 22 }}>
        {p.mode === "quote" && !p.highlightDraft ? (
          <Button
            label={p.busy ? "Saving…" : SAVE_LABEL.quote}
            icon="bookmarkAdd"
            height={56}
            onPress={() => {
              if (p.busy) return;
              if (reason) setTried(true);
              else p.onSave();
            }}
          />
        ) : (
          <SplitButton
            label={
              p.busy
                ? "Saving…"
                : p.highlightDraft
                  ? "Save highlight"
                  : SAVE_LABEL[p.mode]
            }
            icon="bookmarkAdd"
            onPress={() => {
              if (p.busy) return;
              if (reason) setTried(true);
              else p.onSave();
            }}
            onMenu={() => p.onPicker("folder")}
            menuLabel="Choose another collection"
          />
        )}
      </Animated.View>
    </View>
  );
}

function inputStyle(color: string) {
  return { color, fontFamily: FONT_FAMILY, padding: 0, includeFontPadding: false } as const;
}

/** The item this link was already saved as (looked up as you type, debounced). */
function useAlreadySaved(link: string) {
  const [dup, setDup] = useState<{ id: string; createdAt: Date } | null>(null);
  useEffect(() => {
    let live = true;
    const t = setTimeout(() => {
      if (!/^https?:\/\/\S+\.\S+/i.test(link)) return void (live && setDup(null));
      void findDuplicate(link).then((d) => live && setDup(d ? { id: d.id, createdAt: d.createdAt } : null));
    }, 300);
    return () => {
      live = false;
      clearTimeout(t);
    };
  }, [link]);
  return dup;
}

/**
 * The link is the main thing: one card with the site tile, the link itself in large type
 * (wrapping, so the whole address shows) and a Paste button; the title is the secondary
 * line underneath, marked with a ↳ arrow.
 */
function LinkFields(p: FormProps) {
  const { colors, dark } = useAppTheme();
  const link = extractUrl(p.url) ?? p.url.trim();
  const dup = useAlreadySaved(link);
  const host = link ? hostOf(link) : "";
  const tone = collectionTones(hostSeed(link || "link"), dark);
  const titleRef = useRef<ComponentRef<typeof TextInput>>(null);
  const [focus, setFocus] = useState<"url" | "title" | null>(null);
  const paste = async () => {
    const t = (await Clipboard.getStringAsync()).trim();
    if (t) p.setUrl(extractUrl(t) ?? t);
  };
  return (
    <View style={{ marginTop: 12, gap: 8 }}>
      <View
        style={{
          borderRadius: 28,
          borderWidth: 2,
          borderColor: focus === "url" ? colors.primary : "transparent",
          backgroundColor: colors.surfaceContainerHigh,
          overflow: "hidden",
        }}
      >
        <View style={{ flexDirection: "row", alignItems: "center", gap: 12, paddingLeft: 12, paddingRight: 8, paddingVertical: 12 }}>
          <View
            style={{
              width: 48,
              height: 48,
              borderRadius: 16,
              alignItems: "center",
              justifyContent: "center",
              backgroundColor: host ? tone.container : colors.primaryContainer,
            }}
          >
            {host ? (
              <Text variant="titleLargeEmphasized" color={tone.onContainer}>
                {glyphFor({ url: link, siteName: null, type: "link", title: host })}
              </Text>
            ) : (
              <Ico name="link" size={24} color={colors.onPrimaryContainer} />
            )}
          </View>
          <View style={{ flex: 1, minWidth: 0 }}>
            <Text variant="labelMedium" color={focus === "url" ? "primary" : "onSurfaceVariant"} numberOfLines={1}>
              {host || "Link"}
            </Text>
            <Input
              value={p.url}
              onChangeText={p.setUrl}
              onFocus={() => setFocus("url")}
              onBlur={() => setFocus(null)}
              placeholder="Paste or type a link"
              placeholderTextColor={colors.onSurfaceVariant}
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="url"
              multiline
              submitBehavior="submit"
              returnKeyType="next"
              onSubmitEditing={() => titleRef.current?.focus()}
              accessibilityLabel="Link"
              style={[
                inputStyle(colors.onSurface),
                Type.titleMedium,
                { fontWeight: "600", maxHeight: 96, paddingVertical: 2, textAlignVertical: "center" },
              ]}
            />
          </View>
          {p.url ? (
            <IconButton icon="close" accessibilityLabel="Clear link" size={44} onPress={() => p.setUrl("")} />
          ) : (
            <Button label="Paste" icon="contentPaste" variant="filled" size="s" height={44} onPress={() => void paste()} />
          )}
        </View>
        <View style={{ height: StyleSheet.hairlineWidth, marginLeft: 72, backgroundColor: colors.outlineVariant }} />
        <View style={{ flexDirection: "row", alignItems: "center", gap: 10, minHeight: 52, paddingLeft: 26, paddingRight: 16 }}>
          <Ico name="subdirectoryArrowRight" size={20} color={focus === "title" ? colors.primary : colors.onSurfaceVariant} />
          <Input
            ref={titleRef}
            value={p.title}
            onChangeText={p.setTitle}
            onFocus={() => setFocus("title")}
            onBlur={() => setFocus(null)}
            placeholder={host ? `Title (optional, else ${host})` : "Title (optional)"}
            placeholderTextColor={colors.onSurfaceVariant}
            accessibilityLabel="Title, optional"
            style={[inputStyle(colors.onSurface), Type.bodyLarge, { flex: 1, minWidth: 0, paddingVertical: 14 }]}
          />
        </View>
      </View>
      {dup && (
        <View
          style={{
            flexDirection: "row",
            alignItems: "center",
            gap: 10,
            paddingLeft: 16,
            paddingRight: 6,
            paddingVertical: 6,
            borderRadius: 20,
            backgroundColor: colors.tertiaryContainer,
          }}
          accessibilityLiveRegion="polite"
        >
          <Ico name="info" size={20} color={colors.onTertiaryContainer} />
          <Text variant="bodyMedium" color={colors.onTertiaryContainer} style={{ flex: 1 }}>
            {`You saved this ${savedOn(dup.createdAt)}.`}
          </Text>
          <Button
            label="Open"
            variant="text"
            size="s"
            onPress={() => router.replace(`/item/${dup.id}`)}
          />
        </View>
      )}
    </View>
  );
}

function QuoteFields(p: FormProps) {
  const { colors } = useAppTheme();
  return (
    <View style={{ marginTop: 12, gap: 8 }}>
      <View
        style={{
          borderRadius: 24,
          paddingHorizontal: 16,
          paddingTop: 14,
          paddingBottom: 10,
          backgroundColor: colors.tertiaryContainer,
        }}
      >
        <Ico name="formatQuote" size={24} color={colors.onTertiaryContainer} />
        <Input
          value={p.quoteText}
          onChangeText={p.setQuoteText}
          multiline
          autoFocus
          placeholder="Type or paste the quote"
          placeholderTextColor={withAlpha(colors.onTertiaryContainer, 0.6)}
          accessibilityLabel="Quote"
          style={[
            inputStyle(colors.onTertiaryContainer),
            Type.titleLarge,
            { minHeight: 96, maxHeight: 200, marginTop: 4, textAlignVertical: "top" },
          ]}
        />
      </View>
      <TextField
        icon="person"
        value={p.quoteSource}
        onChangeText={p.setQuoteSource}
        placeholder="Who said it, or a link (optional)"
        autoCorrect={false}
        accessibilityLabel="Quote source"
      />
    </View>
  );
}

/**
 * Title, then the note text as a card showing the rendered Markdown. Tapping the card opens
 * the full-screen writer; "Back to note" returns here (title, collection, Save).
 */
function NoteFields(p: FormProps) {
  const { colors } = useAppTheme();
  const [writing, setWriting] = useState(false);
  const has = !!p.noteBody.trim();
  return (
    <View style={{ marginTop: 12, gap: 8 }}>
      <TextField
        look="filled"
        textVariant="titleLargeEmphasized"
        value={p.noteTitle}
        onChangeText={p.setNoteTitle}
        placeholder="Title"
        accessibilityLabel="Note title"
        returnKeyType="next"
        onSubmitEditing={() => setWriting(true)}
      />
      <PressableSurface
        corner={24}
        pressedCorner={18}
        onPress={() => setWriting(true)}
        accessibilityLabel={has ? "Edit note text" : "Write the note"}
        style={{
          minHeight: 200,
          maxHeight: 360,
          overflow: "hidden",
          paddingHorizontal: 16,
          paddingTop: 12,
          paddingBottom: 16,
          backgroundColor: colors.surfaceContainerHigh,
        }}
      >
        <View style={{ flexDirection: "row", alignItems: "center", gap: 6 }}>
          <Ico name="markdown" size={18} color={colors.primary} />
          <Text variant="labelLargeEmphasized" color="primary" style={{ flex: 1 }}>
            Note text
          </Text>
          <View
            style={{
              flexDirection: "row",
              alignItems: "center",
              gap: 4,
              height: 32,
              paddingHorizontal: 12,
              borderRadius: 16,
              backgroundColor: colors.secondaryContainer,
            }}
          >
            <Ico name="edit" size={16} color={colors.onSecondaryContainer} />
            <Text variant="labelLarge" color="onSecondaryContainer" style={{ fontWeight: "700" }}>
              {has ? "Edit" : "Write"}
            </Text>
          </View>
        </View>
        {has ? (
          <View pointerEvents="none">
            <MarkdownView markdown={p.noteBody} />
          </View>
        ) : (
          <Text variant="bodyLarge" color="onSurfaceVariant" style={{ marginTop: 12 }}>
            Tap to write. Opens full screen, with Markdown tools above the keyboard.
          </Text>
        )}
      </PressableSurface>
      {writing && (
        <MarkdownWriter
          initial={p.noteBody}
          heading={p.noteTitle.trim() || undefined}
          backLabel="Back to note"
          onChange={p.setNoteBody}
          onBack={(md) => {
            p.setNoteBody(md);
            setWriting(false);
          }}
        />
      )}
    </View>
  );
}

/** Kinds Stash shows itself; anything else is kept and opened in another app. */
function opensInStash(f: NonNullable<Extract<CaptureDraft, { kind: "bookmark" }>["file"]>, type: string) {
  return type === "pdf" || type === "image" || !!textFileKind({ mimeType: f.mimeType, fileName: f.fileName ?? f.path });
}

function FileFields(p: FormProps) {
  const { colors } = useAppTheme();
  const pick = async () => {
    const res = await keepUnlocked(() => DocumentPicker.getDocumentAsync({
      type: "*/*",
      multiple: true,
      copyToCacheDirectory: true,
    }));
    if (res.canceled) return;
    const picked: CaptureDraft[] = res.assets.map((a) => {
      const file = {
        path: a.uri,
        fileName: a.name,
        mimeType: a.mimeType ?? null,
        size: a.size ?? null,
      };
      return {
        kind: "bookmark",
        type: typeForFile(file),
        title: a.name.replace(/\.[a-z0-9]+$/i, ""),
        file,
      };
    });
    p.setFiles([...p.files, ...picked]);
  };
  return (
    <View style={{ marginTop: 12, gap: 8 }}>
      <PressableSurface
        corner={24}
        onPress={() => void pick()}
        accessibilityLabel="Choose files"
        style={{
          minHeight: 132,
          paddingVertical: 16,
          paddingHorizontal: 20,
          borderWidth: 2,
          borderStyle: "dashed",
          borderColor: colors.outline,
          alignItems: "center",
          justifyContent: "center",
          gap: 8,
        }}
      >
        <View
          style={{
            width: 48,
            height: 48,
            borderRadius: 16,
            alignItems: "center",
            justifyContent: "center",
            backgroundColor: colors.secondaryContainer,
          }}
        >
          <Ico
            name="uploadFile"
            size={24}
            color={colors.onSecondaryContainer}
          />
        </View>
        <Text variant="labelLargeEmphasized">{p.files.length ? "Add more files" : "Choose files"}</Text>
        <Text variant="labelMedium" color="onSurfaceVariant" style={{ textAlign: "center" }}>
          Any type. PDFs, images and text open in Stash; the rest opens in the right app.
        </Text>
      </PressableSurface>
      {p.files.length > 1 && <GroupToggle {...p} />}
      {p.files.map((f, i) =>
        f.kind === "bookmark" && f.file ? (
          <Animated.View
            key={`${f.title}-${i}`}
            entering={enterRise}
            layout={reflow}
            style={{
              flexDirection: "row",
              alignItems: "center",
              gap: 12,
              padding: 10,
              borderRadius: 20,
              backgroundColor: colors.surfaceContainerHighest,
            }}
          >
            <View
              style={{
                width: 44,
                height: 44,
                borderRadius: 12,
                alignItems: "center",
                justifyContent: "center",
                backgroundColor: colors.tertiaryContainer,
              }}
            >
              <Text
                variant="labelMedium"
                color="onTertiaryContainer"
                style={{ fontWeight: "800", fontSize: 11 }}
              >
                {f.type === "pdf" ? "PDF" : f.type === "image" ? "IMG" : fileGlyph({ fileName: f.file.fileName, mimeType: f.file.mimeType })}
              </Text>
            </View>
            <View style={{ flex: 1, minWidth: 0 }}>
              <Text variant="labelLargeEmphasized" numberOfLines={1}>
                {f.title}
              </Text>
              <Text variant="bodySmall" color="onSurfaceVariant" numberOfLines={1}>
                {[formatBytes(f.file.size), opensInStash(f.file, f.type) ? "Opens in Stash" : "Opens in another app"]
                  .filter(Boolean)
                  .join(" · ")}
              </Text>
            </View>
            <IconButton
              icon="close"
              accessibilityLabel={`Remove ${f.title}`}
              size={40}
              onPress={() => p.setFiles(p.files.filter((_, j) => j !== i))}
            />
          </Animated.View>
        ) : null,
      )}
    </View>
  );
}

const fileNames = (files: CaptureDraft[]) =>
  files.flatMap((f) => (f.kind === "bookmark" && f.file ? [f.file.fileName || f.title] : []));

/** Several files picked: a switch to put them all in one new folder, with its name. */
function GroupToggle(p: FormProps) {
  const { colors } = useAppTheme();
  const { data: inside } = useDbQuery(
    () => (p.dirId ? getDir(p.dirId) : Promise.resolve(undefined)),
    [p.dirId],
    undefined,
  );
  const suggested = batchFolderName(fileNames(p.files));
  return (
    <Animated.View
      entering={enterRise}
      layout={reflow}
      style={{
        borderRadius: 20,
        paddingVertical: 10,
        paddingHorizontal: 14,
        gap: 10,
        backgroundColor: colors.surfaceContainerHigh,
      }}
    >
      <View style={{ flexDirection: "row", alignItems: "center", gap: 12 }}>
        <Ico name="createNewFolder" size={22} color={colors.onSurfaceVariant} />
        <View style={{ flex: 1 }}>
          <Text variant="labelLargeEmphasized">{`Put all ${p.files.length} in a new folder`}</Text>
          <Text variant="bodySmall" color="onSurfaceVariant" numberOfLines={1}>
            {p.groupFiles
              ? inside
                ? `Inside ${inside.name}`
                : "Shows up on Home"
              : "Saved as separate items"}
          </Text>
        </View>
        <Switch
          value={p.groupFiles}
          onValueChange={p.setGroupFiles}
          accessibilityLabel="Put the files in a new folder"
        />
      </View>
      {p.groupFiles && (
        <Animated.View entering={enterFade} exiting={exitFade}>
          <TextInput
            value={p.groupName}
            onChangeText={p.setGroupName}
            placeholder={suggested}
            placeholderTextColor={colors.onSurfaceVariant}
            maxLength={60}
            returnKeyType="done"
            accessibilityLabel="New folder name"
            style={{
              height: 48,
              borderRadius: 16,
              paddingHorizontal: 14,
              backgroundColor: colors.surfaceContainerHighest,
              color: colors.onSurface,
              fontFamily: FONT_FAMILY,
              ...Type.bodyLarge,
            }}
          />
        </Animated.View>
      )}
    </Animated.View>
  );
}

function TagRow(p: FormProps) {
  const { colors } = useAppTheme();
  const link = extractUrl(p.url) ?? "";
  const s = useSuggestions(
    {
      title: p.title || p.highlightDraft?.text,
      url: link || p.highlightDraft?.sourceUrl,
    },
    [],
    5,
  );
  const shown = useMemo(() => {
    const ids = new Set([...s.tags.map((t) => t.id), ...p.tagIds]);
    return [...ids];
  }, [s.tags, p.tagIds]);
  // Selected tags can come from the full picker (or be created there), not just the
  // suggestions, so resolve labels against every tag. Live, so new tags show at once.
  const { data: allTags } = useDbQuery(listTags, [], []);
  const names = useMemo(
    () => new Map([...allTags, ...s.tags].map((t) => [t.id, t.name])),
    [allTags, s.tags],
  );
  useEffect(() => {
    if (!p.folderId && s.folderId) p.setFolderId(s.folderId);
    // Only adopt the suggested collection once, when nothing was chosen.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [s.folderId]);
  return (
    <View>
      <View
        style={{
          flexDirection: "row",
          alignItems: "center",
          gap: 6,
          marginHorizontal: 8,
          marginTop: 18,
          marginBottom: 8,
        }}
      >
        <Ico name="autoAwesome" size={16} color={colors.primary} />
        <Text variant="titleSmallEmphasized" color="primary">
          {shown.length ? "Suggested tags" : "Tags"}
        </Text>
      </View>
      <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 8 }}>
        {shown.map((id) => (
          <Chip
            key={id}
            label={`#${names.get(id) ?? ""}`}
            selected={p.tagIds.includes(id)}
            onPress={() =>
              p.setTagIds(
                p.tagIds.includes(id)
                  ? p.tagIds.filter((x) => x !== id)
                  : [...p.tagIds, id],
              )
            }
          />
        ))}
        <Chip
          label="Tag"
          icon="add"
          onPress={() => p.onPicker("tags")}
          accessibilityLabel="Add tags"
        />
      </View>
    </View>
  );
}

/** Inbox + the two most relevant collections as a connected group; "More" opens the full list. */
function CollectionRow({
  folderId,
  setFolderId,
  onMore,
}: {
  folderId: string | null;
  setFolderId: (id: string | null) => void;
  onMore: () => void;
}) {
  const { data: collections } = useCollections();
  const recent = [...collections].sort(
    (a, b) => b.updatedAt.getTime() - a.updatedAt.getTime(),
  );
  const chosen = collections.find((c) => c.id === folderId);
  const top = [
    ...(chosen ? [chosen] : []),
    ...recent.filter((c) => c.id !== folderId),
  ].slice(0, 2);
  const items = [
    { key: "inbox", label: "Inbox" },
    ...top.map((c) => ({ key: c.id, label: c.name })),
  ];
  // Naming a new collection right here, without leaving the sheet.
  const [naming, setNaming] = useState(false);
  const [name, setName] = useState("");
  const create = async () => {
    const n = name.trim();
    if (!n) return;
    const id = await createFolder({ name: n });
    setFolderId(id);
    setName("");
    setNaming(false);
  };
  return (
    <View>
      <View
        style={{
          flexDirection: "row",
          alignItems: "center",
          justifyContent: "space-between",
          marginHorizontal: 8,
          marginTop: 18,
          marginBottom: 8,
        }}
      >
        <Text variant="titleSmallEmphasized" color="primary">
          Collection
        </Text>
        <View style={{ flexDirection: "row" }}>
          <Button
            label={naming ? "Cancel" : "New"}
            variant="text"
            size="xs"
            onPress={() => setNaming((v) => !v)}
          />
          {collections.length > 2 && !naming && (
            <Button label="More" variant="text" size="xs" onPress={onMore} />
          )}
        </View>
      </View>
      {naming && (
        <View
          style={{
            flexDirection: "row",
            alignItems: "center",
            gap: 8,
            marginBottom: 8,
          }}
        >
          <TextField
            value={name}
            onChangeText={setName}
            autoFocus
            placeholder="Collection name"
            returnKeyType="done"
            onSubmitEditing={() => void create()}
            accessibilityLabel="New collection name"
            style={{ flex: 1, minHeight: 48 }}
            inputStyle={{ paddingVertical: 10 }}
          />
          <Button
            label="Create"
            size="s"
            onPress={() => void create()}
          />
        </View>
      )}
      <ButtonGroup
        items={items}
        value={folderId ?? "inbox"}
        onChange={(k) => setFolderId(k === "inbox" ? null : k)}
        accessibilityLabel="Collection"
        height={44}
        selectedColors={{ bg: "primaryContainer", fg: "onPrimaryContainer" }}
      />
    </View>
  );
}

function SavedView({
  saved,
  onUndo,
  onView,
}: {
  saved: Saved;
  onUndo: () => void;
  onView: () => void;
}) {
  const { colors, dark } = useAppTheme();
  const { data: collections } = useCollections();
  const [shape, setShape] = useState<"circle" | "cookie9Sided">("circle");
  useEffect(() => {
    const t = setTimeout(() => setShape("cookie9Sided"), 60);
    return () => clearTimeout(t);
  }, []);
  const folder = collections.find((c) => c.id === saved.folderId) ?? null;
  const tone = folder ? collectionTones(folderSeed(folder), dark) : null;
  const { data: dir } = useDbQuery(
    () => (saved.createdDirId ? getDir(saved.createdDirId) : Promise.resolve(undefined)),
    [saved.createdDirId],
    undefined,
  );
  const where =
    dir ? `new folder ${dir.name}` : folder?.name ?? (saved.mode === "quote" ? "Quotes" : saved.highlightIds.length ? "Highlights" : "Inbox");
  return (
    <Animated.View
      entering={enterRise}
      style={{ alignItems: "center", paddingTop: 12, paddingBottom: 8, gap: 6 }}
    >
      <View
        style={{
          width: 96,
          height: 96,
          alignItems: "center",
          justifyContent: "center",
        }}
      >
        <MorphingShape
          shape={shape}
          size={96}
          color={tone?.container ?? colors.primaryContainer}
          rotation={shape === "circle" ? 0 : 20}
          fit="box"
        />
        <View style={{ position: "absolute" }}>
          <Ico
            name="check"
            size={44}
            color={tone?.onContainer ?? colors.onPrimaryContainer}
          />
        </View>
      </View>
      <Text
        variant="headlineSmallEmphasized"
        style={{ marginTop: 10, textAlign: "center" }}
      >
        {saved.alreadySavedAt ? "Already in your stash" : `Saved to ${where}`}
      </Text>
      <Text
        variant="bodyMedium"
        color="onSurfaceVariant"
        style={{ textAlign: "center" }}
      >
        {saved.alreadySavedAt
          ? `You saved this link ${savedOn(saved.alreadySavedAt)}.`
          : SAVED_HINT[saved.mode]}
      </Text>
      <View style={{ alignSelf: "stretch", gap: 4, marginTop: 18 }}>
        {saved.viewId && (
          <Button
            label={saved.createdDirId ? "Open folder" : "View item"}
            icon="arrowForward"
            variant="filled"
            height={56}
            onPress={onView}
          />
        )}
        {saved.bookmarkIds.length + saved.highlightIds.length > 0 && (
          <Button
            label="Undo save"
            variant="text"
            size="s"
            height={48}
            onPress={onUndo}
          />
        )}
      </View>
    </Animated.View>
  );
}
