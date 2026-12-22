# XSR Expense Manager – ആദ്യ പതിപ്പ്

## ഉൾപ്പെടുത്തിയിരിക്കുന്നത്
- Room database ഉപയോഗിച്ചുള്ള offline expense storage
- Home dashboard: petrol cost, other cost, total cost, distance, fuel litres, estimated average mileage
- Add Expense: date, odometer, petrol rate, petrol amount, other amount, category, notes
- Date-to-date PDF report: PDF share/save
- JSON backup & restore: Android file picker വഴി Google Drive ലഭ്യമാണെങ്കിൽ Drive-ൽ save/open ചെയ്യാം

## പ്രധാന കുറിപ്പ്
ഈ പതിപ്പിൽ Google Drive-നുള്ള നേരിട്ടുള്ള API sign-in/scheduled sync ഇല്ല. Android file picker ഉപയോഗിച്ച് Drive-ൽ backup file save ചെയ്യുന്നതും പിന്നീട് തിരികെ restore ചെയ്യുന്നതുമാണ്. നേരിട്ടുള്ള OAuth sync അടുത്ത ഘട്ടത്തിൽ ചേർക്കാം.

## Build ചെയ്യാനുള്ള വഴി (4 GB RAM laptop-ിന്)
1. GitHub-ൽ ഒരു പുതിയ private repository സൃഷ്ടിക്കുക.
2. ഈ ZIP extract ചെയ്ത് എല്ലാ ഫയലുകളും repository-ലേക്ക് upload ചെയ്യുക.
3. GitHub Actions workflow run ചെയ്യുക.
4. Actions → workflow run → Artifacts-ൽ നിന്ന് APK download ചെയ്യുക.
5. APK ഫോണിൽ തുറന്ന് install ചെയ്യുക. ആദ്യമായി ആവശ്യപ്പെട്ടാൽ “Install unknown apps” അനുവദിക്കുക.

ഈ project-ന്റെ build workflow `.github/workflows/android.yml`-ൽ ഉൾപ്പെടുത്തിയിട്ടുണ്ട്.
