# BUG-086 Manual Sweep

Needs an expired account and `adb`.

1. Add the account beside a working one. Close the app.
2. `adb shell dumpsys jobscheduler | grep -A20 dev.quiblo`, once after a minute and once after an hour.
   **Expect:** the next run is days away both times.
3. **Fail if** a run is due within minutes or hours.
