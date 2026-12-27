# GitHub APK Build & Google Sign-In Setup Guide

This guide explains how to build the signed debug APK on GitHub Actions with **working Google Sign-In** and **no merge conflicts**—without storing secrets in code.

## 1. One-Time GitHub Actions Secrets Setup

Instead of manually uploading config files to your `main` branch (which causes merge conflicts on pull), store both items as **GitHub Actions repository secrets**:

1. Open your **private** GitHub repository → **Settings** → **Secrets and variables** → **Actions**.
2. Tap **New repository secret** and add:
   - **`GOOGLE_SERVICES_JSON_BASE64`** — Paste either the raw contents of `app/google-services.json` **or** its Base64 string.
   - **`DEBUG_KEYSTORE_BASE64`** — Paste the exact contents of `debug.keystore.base64` from the AI Studio file explorer.
3. Open the **Actions** tab → **Build ZIO Debug APK** → **Run workflow** (or push to `main`).

The workflow automatically strips accidental spaces/line breaks, verifies the package name and Web OAuth client, confirms the keystore SHA-1 matches `app/google-services.json`, builds the APK, and uploads **`VoiceOrb-debug-apk`**.

> **Note:** Keep your repository **private**. Never paste `app/google-services.json` or `debug.keystore.base64` into public repos, issues, or workflow files.

## 2. Avoiding Future Merge Conflicts

- If both AI Studio and GitHub `main` have separate copies of `app/google-services.json`, choose **Keep AI Studio / local version** during conflict resolution (or remove the extra copy on GitHub once `GOOGLE_SERVICES_JSON_BASE64` is added as a secret).
- Secrets added under **Settings → Secrets and variables → Actions** are never overwritten by Git pulls or pushes.

## 3. Google Sign-In & Connectors Checklist

1. **Firebase Console → Authentication → Sign-in method:** Ensure **Google** is enabled and a **Support Email** is set.
2. **Google Cloud Console → OAuth consent screen:** Add your Google account under **Test users** (or switch the app to **In production** for general sign-in).
3. **Google Workspace connectors** (Gmail, Calendar, Drive, Docs, Sheets, Slides, Forms, Chat, Contacts): Enable the corresponding APIs in **Google Cloud Console → APIs & Services → Library** for the same project and include the required scopes on the consent screen.
4. **MCP connectors:** Use each server's HTTPS URL and optional auth token directly inside the app—they do not depend on `app/google-services.json`.

## 4. What Not To Do

- Do **not** generate a random `debug.keystore` in GitHub Actions—an unregistered SHA-1 breaks Google Sign-In and Google Workspace OAuth immediately.
- Do **not** delete `.gitignore`—it prevents temporary build folders, `.env`, and raw `debug.keystore` from cluttering the repository.
