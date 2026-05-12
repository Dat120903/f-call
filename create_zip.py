import os
import zipfile
import sys

def zip_directory(directory_path, output_path):
    with zipfile.ZipFile(output_path, 'w', zipfile.ZIP_DEFLATED) as zipf:
        for root, dirs, files in os.walk(directory_path):
            for file in files:
                file_path = os.path.join(root, file)
                # Calculate relative path from the root directory
                arcname = os.path.relpath(file_path, directory_path)
                arcname = arcname.replace(os.path.sep, '/')
                zip_info = zipfile.ZipInfo.from_file(file_path, arcname)
                # Ensure execution bit for Magisk scripts
                if arcname.endswith('.sh') or '/update-binary' in arcname:
                    zip_info.external_attr = 0o100755 << 16
                else:
                    zip_info.external_attr = 0o100644 << 16
                
                with open(file_path, 'rb') as f:
                    zipf.writestr(zip_info, f.read())
                print(f"Adding: {arcname}")

if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("Usage: python create_zip.py <directory_to_zip> <output_zip_path>")
        sys.exit(1)
    
    source_dir = sys.argv[1]
    output_zip = sys.argv[2]
    
    print(f"Zipping {source_dir} to {output_zip}...")
    zip_directory(source_dir, output_zip)
    print("Done.")
