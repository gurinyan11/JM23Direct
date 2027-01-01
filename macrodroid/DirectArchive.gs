// Install in a separate Apps Script project under the Gmail account used for both sending and receiving.
// Run collectDirect manually once, then add a time-based trigger for this function.
function collectDirect() {
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(1000)) return;
  try {
    const me = Session.getEffectiveUser().getEmail().toLowerCase();
    if (!me) throw Error('実行アカウントの確認が必要です');
    const props = PropertiesService.getScriptProperties();
    let target;
    let failures = 0;
    const query = 'from:me to:me subject:JM23Direct subject:Archive has:attachment';
    for (let offset = 0; ; offset += 20) {
      const threads = GmailApp.search(query, offset, 20);
      for (const thread of threads) for (const m of thread.getMessages()) {
        const match = /^\[JM23Direct\] Weekly Archive (JM23Direct_([a-f0-9]{64})\.tar\.gz)$/.exec(m.getSubject());
        if (!match || directMailbox(m.getFrom()) !== me || directMailbox(m.getTo()) !== me) continue;
        const key = 'direct.' + m.getId();
        if (props.getProperty(key) === match[2]) continue;
        try {
          const files = m.getAttachments({includeInlineImages:false});
          if (files.length !== 1 || files[0].getName() !== match[1]) throw Error('添付不一致');
          const attachment = files[0], bytes = attachment.getBytes();
          if (!bytes.length || bytes.length > 15728640 || directHash(bytes) !== match[2]) throw Error('添付検証失敗');
          if (!target) target = directFolder(directFolder(DriveApp.getRootFolder(),'JM23_LOG'),'DIRECT');
          const found = target.getFilesByName(match[1]);
          const file = found.hasNext() ? found.next() : target.createFile(attachment.copyBlob().setName(match[1]));
          if (found.hasNext() || file.getSize() !== bytes.length ||
              directHash(file.getBlob().getBytes()) !== match[2]) throw Error('保存後の検証失敗');
          props.setProperty(key, match[2]);
        } catch (e) {
          failures++;
          console.error(m.getId(), String(e));
        }
      }
      if (threads.length < 20) break;
    }
    if (failures) throw Error('未回収 ' + failures + ' 件。実行ログを確認してください');
  } finally {
    lock.releaseLock();
  }
}
function directFolder(parent, name) {
  const matches = parent.getFoldersByName(name);
  if (!matches.hasNext()) return parent.createFolder(name);
  const folder = matches.next();
  if (matches.hasNext()) throw Error('同名フォルダが複数あります ' + name);
  return folder;
}
function directMailbox(raw) {
  return raw.trim().replace(/^[^<>]*<([^<>]+)>$/, '$1').toLowerCase();
}
function directHash(bytes) {
  return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, bytes)
    .map(v => ('0' + (v & 255).toString(16)).slice(-2)).join('');
}
