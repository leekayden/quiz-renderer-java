package com.kayde.quizrenderer.core.quiz;

/**
 * A labelled choice used by every list-shaped question part: single/multiple
 * options, ordering items, matching prompts and responses. Labels support
 * Markdown + LaTeX, so they stay raw strings until rendered.
 */
public record QOption(String id, String label) {}
