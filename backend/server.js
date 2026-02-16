import 'dotenv/config';
import express from 'express';
import OpenAI from 'openai';

// Deprecated by default runtime path.
// Kept for future fallback routing from the Android app.
const port = Number(process.env.PORT || 8080);
const model = process.env.OPENAI_MODEL || 'gpt-4.1-mini';
const apiKey = process.env.OPENAI_API_KEY;

if (!apiKey) {
  throw new Error('OPENAI_API_KEY is required');
}

const app = express();
const client = new OpenAI({ apiKey });

app.use(express.json({ limit: '1mb' }));

app.get('/healthz', (_req, res) => {
  res.json({ ok: true, service: 'sous-backend', timestamp: new Date().toISOString() });
});

app.post('/v1/cooking/turn', async (req, res) => {
  const {
    sessionId,
    recipeId,
    stepIndex,
    stepText,
    userUtterance,
    transcriptWindow = [],
  } = req.body || {};

  if (
    typeof sessionId !== 'string' ||
    typeof recipeId !== 'string' ||
    typeof stepIndex !== 'number' ||
    typeof stepText !== 'string' ||
    typeof userUtterance !== 'string'
  ) {
    return res.status(400).json({
      code: 'invalid_request',
      message: 'sessionId, recipeId, stepIndex, stepText, and userUtterance are required',
      requestId: req.headers['x-request-id'] || null,
    });
  }

  try {
    const prompt = [
      `Session: ${sessionId}`,
      `Recipe: ${recipeId}`,
      `Current step index: ${stepIndex}`,
      `Current step instruction: ${stepText}`,
      `User question: ${userUtterance}`,
      'Recent transcript:',
      ...transcriptWindow,
    ].join('\n');

    const response = await client.responses.create({
      model,
      instructions: [
        'You are a concise cooking copilot.',
        'Answer only the user\'s clarification question for the current step.',
        'Do not move to the next step unless the user explicitly says done or next.',
        'Keep response under 60 words and practical.',
      ].join(' '),
      input: prompt,
    });

    const spokenText = (response.output_text || '').trim() ||
      'Continue this step, and tell me when you are done.';

    return res.json({
      spokenText,
      shouldAdvanceStep: false,
      waitForConfirmation: true,
      suggestedTimerSec: null,
      followUpPrompt: null,
    });
  } catch (error) {
    const message = error?.message || 'Upstream provider failed';
    return res.status(502).json({
      code: 'upstream_error',
      message,
      requestId: req.headers['x-request-id'] || null,
    });
  }
});

app.listen(port, () => {
  console.log(`sous-backend listening on :${port}`);
});

