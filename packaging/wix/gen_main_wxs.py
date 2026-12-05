"""Generate packaging/wix/main.wxs from the stock jpackage main.wxs.

Usage: python gen_main_wxs.py <stock main.wxs> <output main.wxs>
The output differs from the stock file only by a header comment and one
block (the "Run Quiz Renderer" checkbox) placed after the UIRef.
"""
import sys

STOCK_FIRST_LINE = '<?xml version="1.0" encoding="utf-8"?>'
ANCHOR = '    <UIRef Id="JpUI"/>'
ADDED = '''
    <!--
      The "Run Quiz Renderer" checkbox on the installer's last page. It
      starts unticked and shows only after a fresh install, not after a
      repair or an upgrade. The label is plain English: the translated
      strings live inside the Java kit and cannot be extended from here.

      The app is started on purpose rather than through its shortcut, so no
      console window opens and the installer does not wait for the app.
    -->
    <Property Id="WIXUI_EXITDIALOGOPTIONALCHECKBOXTEXT" Value="Run Quiz Renderer" />
    <CustomAction Id="JpLaunchApp"
                  Directory="INSTALLDIR"
                  ExeCommand='"[INSTALLDIR]$(var.JpAppName).exe"'
                  Execute="immediate"
                  Impersonate="yes"
                  Return="asyncNoWait" />
    <UI>
      <Publish Dialog="ExitDialog" Control="Finish" Event="DoAction" Value="JpLaunchApp">
        WIXUI_EXITDIALOGOPTIONALCHECKBOX = 1 AND NOT Installed
      </Publish>
    </UI>
'''
COMMENT = """<!--
  Generated from the stock jpackage main.wxs by gen_main_wxs.py; do not edit
  by hand. It differs from the stock file by one block after the UIRef: the
  "Run Quiz Renderer" checkbox on the installer's last page. The stock file
  offers only overrides.wxi for additions, and that file sits outside the
  product section, where neither a property nor a custom action may stand.

  After a Java update, regenerate this file from the new stock main.wxs,
  which the jimage tool can extract from the Java kit's lib/modules file
  (the stock file is the one called main.wxs under jdk/jpackage/internal).
-->
"""


def main() -> None:
    stock, out = sys.argv[1:3]
    with open(stock, encoding="utf-8", newline="") as handle:
        lines = handle.read().split("\n")
    if lines[0] != STOCK_FIRST_LINE or not lines[1].startswith("<Wix "):
        raise SystemExit("unexpected start of stock main.wxs")
    body = lines[1:]
    if body.count(ANCHOR) != 1:
        raise SystemExit("UIRef anchor not found exactly once")
    at = body.index(ANCHOR) + 1
    body[at:at] = ADDED.rstrip("\n").split("\n")
    with open(out, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join([STOCK_FIRST_LINE, COMMENT.rstrip("\n")] + body))


if __name__ == "__main__":
    main()
