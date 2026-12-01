Generate a quiz JSON document for the Quiz Renderer app. Output ONLY valid JSON matching this schema (no commentary, no markdown fences):

{
  "id?": "string",
  "title": "string",
  "description?": "string",
  "coverNotes?": string[],                               // 3–5 concrete points shown on the cover screen
  "feedbackMode": "immediate" | "deferred" | "none",  // default "immediate"
  "timeLimit?": number,                                  // seconds; omit/0 = no limit
  "shuffleQuestions?": boolean,                          // default false
  "shuffleOptions?": boolean,                            // default false
  "questions": Question[]
}

Question (discriminated by "type"):

// shared on every question: id, text (Markdown+LaTeX), hint?, explanation?, points=1
// options/prompts/responses/items are arrays of { id, label }
"single":        { options: [{id,label}], answer: "<optionId>" }
"multiple":      { options: [{id,label}], answers: ["<optionId>", ...] }
"true-false":    { answer: true | false }
"ordering":      { items: [{id,label}], answer: ["<itemId>", ...] }
"matching":      { prompts: [{id,label}], responses: [{id,label}], answer: { "<promptId>": "<responseId>", ... } }

Rich text in `text`, `hint`, `explanation`, `label`: Markdown, GFM tables, inline LaTeX `$...$`, display LaTeX `$$...$$`.

Example (one of each supported type, minimal):

{
  "title": "Sample Quiz",
  "questions": [
    { "type": "single",     "id": "q1", "text": "Pick one", "options": [{"id":"a","label":"A"},{"id":"b","label":"B"}], "answer": "a" },
    { "type": "multiple",   "id": "q2", "text": "Pick any", "options": [{"id":"a","label":"A"},{"id":"b","label":"B"},{"id":"c","label":"C"}], "answers": ["a","c"] },
    { "type": "true-false", "id": "q3", "text": "T/F?", "answer": true },
    { "type": "ordering",   "id": "q4", "text": "Order", "items": [{"id":"a","label":"1"},{"id":"b","label":"2"}], "answer": ["a","b"] },
    { "type": "matching",   "id": "q5", "text": "Match", "prompts": [{"id":"p1","label":"x"}], "responses": [{"id":"r1","label":"1"}], "answer": {"p1":"r1"} }
  ]
}
