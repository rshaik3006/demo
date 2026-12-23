# Job Agent

A Spring AI agent that runs on your computer. It learns your work and tech stack, finds matching jobs, tailors your
resume to each job description, and fills in the application in a real browser window. You review it and press Submit.

## Run it

You need [Java 17 or newer](https://adoptium.net) and a [Claude API key](https://platform.claude.com).

- **Windows:** double-click `start.bat`.
- **macOS or Linux:** run `sh start.sh` in this folder.

The first run asks for the key and saves it in `.env`, which Git ignores. When you see "Started JobAgentApplication",
open http://localhost:8080. The first browser action downloads Chromium, which takes a few minutes. Close the window or
press Ctrl+C to stop.

## Use it

1. Import your resume, then describe your current responsibilities and technologies.
2. Fill in "Answers for every application" (work authorization, salary, notice period and so on).
3. List companies or industries to avoid under "Do not apply", or tell the agent. Those jobs are refused.
   "Job preferences" starts as remote only and open to Canada; jobs that break it are refused too.
4. Ask the agent, for example "Find remote senior Java roles in Canada", or paste a job URL.
5. Tell it to apply. It tailors the resume and fills in the form.
6. Check the form in the browser window and press Submit. Then click "I submitted it".

## What it will not do

- **Submit.** No code presses a submit button. It clicks only "Apply", and "Next" or "Continue" on multi-page forms.
- **Invent experience.** Employers, titles and dates are copied from your profile by code. Skills, numbers and
  technologies from the job ad that are not in your profile are removed and listed. Other wording is not checked, so
  read the resume before you submit.
- **Guess personal answers.** Work authorization, salary, demographics and similar questions use only your saved
  answers. Consent and certification boxes are left for you.
- **Solve CAPTCHAs or sign in.** Do that in the browser window, then click "Fill again". Logins are remembered.

Search covers Greenhouse, Lever, Ashby, Workable and SmartRecruiters (`jobagent.search.domains`). Some sites, LinkedIn
and Indeed among them, restrict automated tools and may limit your account; apply on the company's own page instead.

## Resume format

PDFs are made to be read by applicant tracking systems: one column, real text, standard headings, no tables, icons or
images, and contact details in the body. Skills in your profile that the job names are always listed. A test reads
the PDF back as plain text to check its order. Every system parses differently, so no format is guaranteed.

## Your data

Everything is stored in `./data`, which Git ignores. Your profile, resume text, job descriptions and form questions are
sent to the Claude API. The app listens only on 127.0.0.1.

The page shows an estimate of what you have spent, by step. To spend less, add one or
both lines to `.env` and restart:

```
JOBAGENT_MODEL=claude-sonnet-5-6
JOBAGENT_LIGHT_MODEL=claude-haiku-5-5
```

The first writes your resume and cover letter. The second does the simpler steps: chat, search, checking jobs,
updating your profile and filling forms.

The default model, `claude-opus-5-6`, requires 30-day data retention at Anthropic. Change it with `JOBAGENT_MODEL`.

## Code

| File | Role |
|---|---|
| `ChatService`, `AgentTools` | The agent: system prompt and the tools it can call |
| `Claude` | All Claude API calls, through Spring AI's `ChatClient` |
| `ProfileService` | Resume import and profile updates |
| `JobService`, `FactGuard` | Search, matching, tailoring and the fact check |
| `ApplicationFiller`, `form-fields.js` | Reading and filling in forms |
| `Settings`, `application.yml` | Model, effort, browser and search settings |

`mvn test` runs the whole flow against a stub Claude API and a sample form.
