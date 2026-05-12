# F-Call Magisk Module Customization Script

# Set useful variables
MOD_NAME="F-Call System Recorder"

ui_print "- Installing $MOD_NAME"

# The 'system' folder in the zip will be automatically moved to $MODPATH/system
# Magisk handles most of the symlinking and overlaying

# Set permissions for the APKs and directories
# 755 for directories, 644 for files
ui_print "- Applying permissions to FCall..."
set_perm_recursive $MODPATH/system/priv-app/FCall 0 0 0755 0644

ui_print "- Applying permissions to FCallApp..."
set_perm_recursive $MODPATH/system/priv-app/FCallApp 0 0 0755 0644

ui_print "- Applying permissions to privapp-permissions..."
set_perm $MODPATH/system/etc/permissions/privapp-permissions-com.fcall.app.xml 0 0 0644

ui_print "- Installation complete!"
ui_print "- Please reboot your device."
