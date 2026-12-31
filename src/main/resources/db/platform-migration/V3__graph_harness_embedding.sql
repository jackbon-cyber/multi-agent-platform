-- 真实嵌入向量以 JSON 数组形式持久化在块上，进程重启不需重付嵌入成本。
ALTER TABLE research_chunk ADD COLUMN IF NOT EXISTS embedding TEXT;
